package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.Fund;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.domain.entity.RecurringDecision;
import com.familyfinance.domain.entity.RecurringItem;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.DecisionStatus;
import com.familyfinance.domain.enumtype.LiabilityStatus;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.SuggestionStatus;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.AcceptSuggestionRequest;
import com.familyfinance.dto.AcceptSuggestionResultDTO;
import com.familyfinance.dto.SuggestionDTO;
import com.familyfinance.dto.SuggestionDecisionRequest;
import com.familyfinance.dto.SuggestionListDTO;
import com.familyfinance.mapper.RecurringMapper;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.AccountingPeriodRepo;
import com.familyfinance.repository.FundRepo;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.RecurringDecisionRepo;
import com.familyfinance.repository.RecurringRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.recurring.AmountPattern;
import com.familyfinance.service.recurring.PlannerItem;
import com.familyfinance.service.recurring.RecurringAmountCalculator;
import com.familyfinance.service.recurring.SuggestionPlanner;
import com.familyfinance.service.recurring.TxLink;
import jakarta.persistence.PersistenceException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Gợi ý thu / chi cố định (spec 005 US2): gợi ý đang chờ được suy ra mỗi lần đọc (research R2);
 * chỉ quyết định ACCEPTED / SKIPPED được lưu. Đồng ý ghi giao dịch qua TransactionService
 * (→ sp_save_transaction) và quyết định trong cùng giao dịch DB (research R4).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RecurringSuggestionService {

    private final RecurringRepo recurringRepo;
    private final RecurringDecisionRepo decisionRepo;
    private final TransactionRepo transactionRepo;
    private final LedgerEntryRepo ledgerEntryRepo;
    private final AccountingPeriodRepo periodRepo;
    private final AccountRepo accountRepo;
    private final FundRepo fundRepo;
    private final LiabilityRepo liabilityRepo;
    private final RecurringItemService itemService;
    private final TransactionService transactionService;
    private final RecurringMapper mapper;
    private final FamilyContext familyContext;
    private final Clock clock;

    /* ===================== Đọc ===================== */

    /** Gợi ý tính theo ngày hôm nay. */
    @Transactional(readOnly = true)
    public SuggestionListDTO list(String month) {
        return list(month, LocalDate.now(clock));
    }

    /** Gợi ý đang chờ; month = null → mọi tháng (Home, FR-020), có month → của tháng đó (FR-021). */
    @Transactional(readOnly = true)
    public SuggestionListDTO list(String month, LocalDate today) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Snapshot snap = snapshot(familyId, today);
        SuggestionListDTO out = new SuggestionListDTO();
        out.setCurrentMonth(YearMonth.from(today).toString());
        for (Suggestion s : snap.suggestions) {
            if (s.status != SuggestionStatus.PENDING || (month != null && !month.equals(s.month.toString()))) {
                continue;
            }
            SuggestionDTO dto = snap.toDto(s);
            out.getItems().add(dto);
            if (dto.getKind() == RecurringKind.INCOME) {
                out.setTotalIncome(out.getTotalIncome() + dto.getAmount());
            } else {
                out.setTotalExpense(out.getTotalExpense() + dto.getAmount());
            }
        }
        out.getItems().sort(Comparator.comparing(SuggestionDTO::getMonth)
                .thenComparing(SuggestionDTO::getSuggestedDate)
                .thenComparing(SuggestionDTO::getName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /* ===================== Đồng ý ===================== */

    /** Chấp nhận gợi ý theo ngày hôm nay. */
    public AcceptSuggestionResultDTO accept(AcceptSuggestionRequest req) {
        return accept(req, LocalDate.now(clock));
    }

    /** Chấp nhận gợi ý: ghi giao dịch và quyết định trong cùng transaction; gửi lại không ghi thêm. */
    public AcceptSuggestionResultDTO accept(AcceptSuggestionRequest req, LocalDate today) {
        UUID familyId = familyContext.getCurrentFamilyId();

        // Gửi lại cùng requestId: trả về kết quả đã ghi, không ghi thêm (FR-015).
        Optional<UUID> replay = ledgerEntryRepo.findFirstByFamilyIdAndIdempotencyKey(familyId, req.getRequestId())
                .map(e -> e.getTransactionId());
        if (replay.isPresent()) {
            Snapshot snap = snapshot(familyId, today);
            Suggestion s = snap.find(req.getRecurringItemId(), req.getMonth());
            return new AcceptSuggestionResultDTO(transactionService.toResponse(transactionService.reload(replay.get())),
                    s != null ? snap.toDto(s) : null);
        }

        Snapshot snap = snapshot(familyId, today);
        Suggestion s = requirePending(snap, req.getRecurringItemId(), req.getMonth(), req.getDecisionVersion());
        RecurringItem item = s.item;

        // Tháng ghi (research R6): tháng của gợi ý, hoặc tháng hiện tại khi tháng gợi ý đã khóa.
        YearMonth current = YearMonth.from(today);
        String target = req.getTargetMonth() != null ? req.getTargetMonth() : s.month.toString();
        boolean sameMonth = target.equals(s.month.toString());
        if (!sameMonth && !(target.equals(current.toString()) && snap.closed(s.month))) {
            throw new BusinessException("SUGGESTION_INVALID_TARGET_MONTH",
                    "Chỉ ghi được vào tháng " + s.month + ", hoặc tháng " + current + " khi tháng " + s.month + " đã khóa");
        }

        Transaction tx = new Transaction();
        tx.setFamilyId(familyId);
        tx.setType(item.getType());
        tx.setAmount(req.getAmount() != null ? req.getAmount() : s.amount);
        // FR-014a: ngày gợi ý của tháng đó; ghi sang tháng hiện tại → hôm nay.
        tx.setDate(req.getDate() != null ? req.getDate() : (sameMonth ? s.suggestedDate : today));
        tx.setClosingMonth(target);
        tx.setOwnerType(req.getOwnerType() != null ? req.getOwnerType() : item.getOwnerType());
        tx.setSource(TransactionSource.RECURRING);
        // Ghi sang tháng khác: không gắn recurring_item_id để không chiếm chỗ gợi ý của tháng đó
        // trong uq_tx_recurring_active; liên kết giữ ở recurring_decisions.
        tx.setRecurringItemId(sameMonth ? item.getId() : null);
        tx.setNote(req.getNote() != null ? req.getNote() : (item.getNote() != null ? item.getNote() : item.getName()));
        applyTargets(tx, item, req);

        Transaction saved;
        try {
            saved = transactionService.execute(tx, req.getRequestId(), null);
        } catch (DataAccessException | PersistenceException e) {
            if (isDuplicate(e)) {
                throw alreadyHandled();
            }
            throw e;
        }

        RecurringDecision d = s.decision != null ? s.decision : newDecision(familyId, item.getId(), s.month);
        d.setStatus(DecisionStatus.ACCEPTED);
        d.setTransactionId(saved.getId());
        d.setDecidedBy(familyContext.getCurrentUserId());
        d.setDecidedAt(OffsetDateTime.now(clock));
        d = saveDecision(d);

        SuggestionDTO dto = snap.toDto(s);
        dto.setStatus(SuggestionStatus.ACCEPTED);
        dto.setTransactionId(saved.getId());
        dto.setDecisionVersion(d.getVersion());
        return new AcceptSuggestionResultDTO(transactionService.toResponseWithWarnings(saved), dto);
    }

    /* ===================== Bỏ qua / hoàn tác ===================== */

    /** Bỏ qua gợi ý theo ngày hôm nay. */
    public SuggestionDTO skip(SuggestionDecisionRequest req) {
        return skip(req, LocalDate.now(clock));
    }

    /** Ghi quyết định bỏ qua gợi ý của tháng. */
    public SuggestionDTO skip(SuggestionDecisionRequest req, LocalDate today) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Snapshot snap = snapshot(familyId, today);
        Suggestion s = requirePending(snap, req.getRecurringItemId(), req.getMonth(), req.getDecisionVersion());
        RecurringDecision d = s.decision != null ? s.decision : newDecision(familyId, s.item.getId(), s.month);
        d.setStatus(DecisionStatus.SKIPPED);
        d.setTransactionId(null);
        d.setDecidedBy(familyContext.getCurrentUserId());
        d.setDecidedAt(OffsetDateTime.now(clock));
        d = saveDecision(d);
        SuggestionDTO dto = snap.toDto(s);
        dto.setStatus(SuggestionStatus.SKIPPED);
        dto.setDecisionVersion(d.getVersion());
        return dto;
    }

    /** Cho gợi ý đã bỏ qua hiện lại. */
    public SuggestionDTO unskip(SuggestionDecisionRequest req) {
        return unskip(req, LocalDate.now(clock));
    }

    /** FR-018: hoàn tác bỏ qua cho tới hết tháng hạch toán của gợi ý. */
    public SuggestionDTO unskip(SuggestionDecisionRequest req, LocalDate today) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Snapshot snap = snapshot(familyId, today);
        Suggestion s = snap.find(req.getRecurringItemId(), req.getMonth());
        if (s == null || s.status != SuggestionStatus.SKIPPED) {
            throw new BusinessException("SUGGESTION_NOT_AVAILABLE", "Gợi ý này không ở trạng thái đã bỏ qua");
        }
        if (s.month.isBefore(YearMonth.from(today))) {
            throw new BusinessException("SUGGESTION_UNSKIP_EXPIRED", "Tháng " + s.month + " đã qua");
        }
        if (req.getDecisionVersion() != null && !req.getDecisionVersion().equals(s.decision.getVersion())) {
            throw alreadyHandled();
        }
        decisionRepo.delete(s.decision);
        decisionRepo.flush();
        SuggestionDTO dto = snap.toDto(s);
        dto.setStatus(SuggestionStatus.PENDING);
        dto.setDecisionVersion(null);
        return dto;
    }

    /* ===================== Nội bộ ===================== */

    /** Gợi ý phải tồn tại, đang chờ và chưa bị người khác xử lý. */
    private Suggestion requirePending(Snapshot snap, UUID itemId, String month, Integer decisionVersion) {
        Suggestion s = snap.find(itemId, month);
        if (s == null) {
            throw new BusinessException("SUGGESTION_NOT_AVAILABLE",
                    "Không có gợi ý cho tháng " + month + " (chưa tới ngày gợi ý, mục tạm dừng hoặc đã lưu trữ)");
        }
        if (s.status != SuggestionStatus.PENDING) {
            throw alreadyHandled();
        }
        if (decisionVersion != null && s.decision != null && !decisionVersion.equals(s.decision.getVersion())) {
            throw alreadyHandled();
        }
        return s;
    }

    /** Lưu quyết định; bị trùng hoặc sửa đồng thời thì báo đã xử lý. */
    private RecurringDecision saveDecision(RecurringDecision d) {
        try {
            return decisionRepo.saveAndFlush(d);
        } catch (DataAccessException | PersistenceException e) {
            if (e instanceof ObjectOptimisticLockingFailureException || isDuplicate(e)) {
                throw alreadyHandled();
            }
            throw e;
        }
    }

    /** Quyết định mới cho một khoản trong một tháng. */
    private static RecurringDecision newDecision(UUID familyId, UUID itemId, YearMonth month) {
        RecurringDecision d = new RecurringDecision();
        d.setRecurringItemId(itemId);
        d.setMonth(month.toString());
        d.setFamilyId(familyId);
        return d;
    }

    /** Tài khoản / quỹ / khoản nợ theo loại mục, có thể ghi đè cho lần này (data-model §1a, §4). */
    private void applyTargets(Transaction tx, RecurringItem item, AcceptSuggestionRequest req) {
        UUID from = req.getAccountFrom() != null ? req.getAccountFrom() : item.getAccountFrom();
        UUID to = req.getAccountTo() != null ? req.getAccountTo() : item.getAccountTo();
        UUID fund = req.getFundId() != null ? req.getFundId() : item.getFundId();
        UUID liability = req.getLiabilityId() != null ? req.getLiabilityId() : item.getLiabilityId();
        switch (item.getType()) {
            case INCOME -> tx.setAccountTo(to);
            case EXPENSE -> {
                tx.setAccountFrom(from);
                tx.setLiabilityId(liability);
                tx.setFundId(liability != null ? fund : null);
                if (liability != null && req.getFundId() != null) {
                    // Đổi quỹ khi trả nợ từ quỹ: tài khoản chi là tài khoản của quỹ đó.
                    fundRepo.findById(req.getFundId()).map(Fund::getAccountId).ifPresent(tx::setAccountFrom);
                }
            }
            case TRANSFER -> {
                tx.setAccountFrom(from);
                tx.setAccountTo(to);
                tx.setFundId(fund);
            }
        }
    }

    /** Lỗi có phải do vi phạm ràng buộc chống trùng không. */
    private static boolean isDuplicate(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (m != null && (m.contains("uq_tx_recurring_active") || m.contains("pk_recurring_decisions"))) {
                return true;
            }
        }
        return false;
    }

    /** Lỗi gợi ý đã được xử lý. */
    private static BusinessException alreadyHandled() {
        return new BusinessException("SUGGESTION_ALREADY_HANDLED", "Gợi ý này đã được xử lý");
    }

    /** Trạng thái mọi gợi ý (mục, tháng) của gia đình tại ngày today. */
    private Snapshot snapshot(UUID familyId, LocalDate today) {
        List<RecurringItem> items = recurringRepo.findByFamilyIdAndArchivedAtIsNull(familyId);
        List<UUID> ids = items.stream().map(RecurringItem::getId).toList();
        Map<UUID, List<Long>> amounts = itemService.cycleAmounts(ids);

        Set<String> activeItemMonth = new HashSet<>();
        if (!ids.isEmpty()) {
            transactionRepo.findActiveRecurringRows(ids)
                    .forEach(r -> activeItemMonth.add(r.getRecurringItemId() + "|" + r.getClosingMonth()));
        }

        Map<String, RecurringDecision> decisions = decisionRepo.findByFamilyId(familyId).stream()
                .collect(Collectors.toMap(d -> d.getRecurringItemId() + "|" + d.getMonth(), Function.identity()));
        List<UUID> decisionTx = decisions.values().stream()
                .map(RecurringDecision::getTransactionId).filter(Objects::nonNull).toList();
        Map<UUID, TxLink> links = new HashMap<>();
        if (!decisionTx.isEmpty()) {
            transactionRepo.findAdjustmentChain(decisionTx).forEach(r ->
                    links.put(r.getId(), new TxLink(r.getId(), Boolean.TRUE.equals(r.getActive()), r.getAdjustsTransactionId())));
        }

        Snapshot snap = new Snapshot(familyId);
        for (RecurringItem item : items) {
            List<Long> cycle = amounts.getOrDefault(item.getId(), List.of());
            if (!RecurringItemService.isValid(item, cycle)) {
                continue;
            }
            AmountPattern pattern = RecurringItemService.patternOf(item, cycle);
            PlannerItem planner = new PlannerItem(pattern, item.getSuggestionDay(),
                    YearMonth.parse(item.getFirstSuggestionMonth()), item.isActive(), item.getArchivedAt() != null);
            for (YearMonth m : SuggestionPlanner.eligibleMonths(planner, today)) {
                String key = item.getId() + "|" + m;
                RecurringDecision d = decisions.get(key);
                Optional<UUID> effective = d != null && d.getTransactionId() != null
                        ? SuggestionPlanner.effectiveTransaction(d.getTransactionId(), links) : Optional.empty();
                SuggestionStatus status = SuggestionPlanner.status(activeItemMonth.contains(key),
                        d != null ? d.getStatus() : null, effective.isPresent());
                Suggestion s = new Suggestion();
                s.item = item;
                s.month = m;
                s.amount = RecurringAmountCalculator.amountFor(pattern, m).orElseThrow();
                s.suggestedDate = SuggestionPlanner.suggestedDate(m, item.getSuggestionDay());
                s.status = status;
                s.decision = d;
                s.transactionId = effective.orElse(null);
                snap.suggestions.add(s);
            }
        }
        return snap;
    }

    /** Một gợi ý đang tính: khoản định kỳ, tháng, trạng thái và quyết định. */
    private static final class Suggestion {
        RecurringItem item;
        YearMonth month;
        long amount;
        LocalDate suggestedDate;
        SuggestionStatus status;
        RecurringDecision decision;
        UUID transactionId;
    }

    /** Gợi ý của một gia đình + tra cứu lười (kỳ đã khóa, tài khoản / quỹ / khoản nợ còn dùng được). */
    private final class Snapshot {
        final UUID familyId;
        final List<Suggestion> suggestions = new ArrayList<>();
        private final Map<YearMonth, Boolean> closed = new HashMap<>();
        private Set<UUID> accountIds;
        private Set<UUID> fundIds;
        private Map<UUID, Liability> liabilities;

        Snapshot(UUID familyId) {
            this.familyId = familyId;
        }

        Suggestion find(UUID itemId, String month) {
            return suggestions.stream()
                    .filter(s -> s.item.getId().equals(itemId) && s.month.toString().equals(month))
                    .findFirst().orElse(null);
        }

        boolean closed(YearMonth m) {
            return closed.computeIfAbsent(m, k -> "CLOSED".equals(periodRepo.periodStatus(familyId, k.toString())));
        }

        SuggestionDTO toDto(Suggestion s) {
            SuggestionDTO dto = mapper.toSuggestion(s.item);
            dto.setMonth(s.month.toString());
            dto.setAmount(s.amount);
            dto.setSuggestedDate(s.suggestedDate);
            dto.setStatus(s.status);
            dto.setPeriodClosed(closed(s.month));
            dto.setNeedsTarget(needsTarget(s.item));
            dto.setDecisionVersion(s.decision != null ? s.decision.getVersion() : null);
            dto.setTransactionId(s.transactionId);
            return dto;
        }

        /** research R11: tài khoản / quỹ / khoản nợ của mục không còn dùng được. */
        private boolean needsTarget(RecurringItem item) {
            if (accountIds == null) {
                accountIds = accountRepo.findAllByFamilyId(familyId).stream().map(Account::getId).collect(Collectors.toSet());
                fundIds = fundRepo.findByFamilyId(familyId).stream().map(Fund::getId).collect(Collectors.toSet());
                liabilities = liabilityRepo.findByFamilyId(familyId).stream()
                        .collect(Collectors.toMap(Liability::getId, Function.identity()));
            }
            if (item.getAccountFrom() != null && !accountIds.contains(item.getAccountFrom())) {
                return true;
            }
            if (item.getAccountTo() != null && !accountIds.contains(item.getAccountTo())) {
                return true;
            }
            if (item.getFundId() != null && !fundIds.contains(item.getFundId())) {
                return true;
            }
            if (item.getLiabilityId() != null) {
                Liability l = liabilities.get(item.getLiabilityId());
                return l == null || l.getStatus() == LiabilityStatus.PAID_OFF;
            }
            return item.getType() == TransactionType.INCOME ? item.getAccountTo() == null : item.getAccountFrom() == null;
        }
    }
}
