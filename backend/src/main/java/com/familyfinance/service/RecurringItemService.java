package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.Fund;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.domain.entity.RecurringAmountPattern;
import com.familyfinance.domain.entity.RecurringItem;
import com.familyfinance.domain.enumtype.DebtSource;
import com.familyfinance.domain.enumtype.DecisionStatus;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.RecurringDeleteResultDTO;
import com.familyfinance.dto.RecurringItemDTO;
import com.familyfinance.dto.RecurringItemRequest;
import com.familyfinance.dto.RecurringPreviewItemDTO;
import com.familyfinance.dto.RecurringPreviewRequest;
import com.familyfinance.mapper.RecurringMapper;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.FundRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.LoanTermsRepo;
import com.familyfinance.repository.RecurringAmountPatternRepo;
import com.familyfinance.repository.RecurringDecisionRepo;
import com.familyfinance.repository.RecurringRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.recurring.AmountPattern;
import com.familyfinance.service.recurring.RecurringAmountCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Cấu hình mục thu / chi cố định (spec 005 US1). Mọi truy vấn lọc theo gia đình đăng nhập.
 * Không ghi giao dịch: chỉ cấu hình; giao dịch do RecurringSuggestionService ghi khi người dùng đồng ý.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RecurringItemService {

    private final RecurringRepo recurringRepo;
    private final RecurringAmountPatternRepo patternRepo;
    private final RecurringDecisionRepo decisionRepo;
    private final TransactionRepo transactionRepo;
    private final AccountRepo accountRepo;
    private final FundRepo fundRepo;
    private final LiabilityRepo liabilityRepo;
    private final LoanTermsRepo loanTermsRepo;
    private final RecurringMapper mapper;
    private final FamilyContext familyContext;
    private final Clock clock;

    /* ===================== Đọc ===================== */

    /** Danh sách khoản định kỳ kèm số tiền tháng này. */
    @Transactional(readOnly = true)
    public List<RecurringItemDTO> list(boolean includeArchived) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<RecurringItem> items = includeArchived
                ? recurringRepo.findByFamilyId(familyId)
                : recurringRepo.findByFamilyIdAndArchivedAtIsNull(familyId);
        Map<UUID, List<Long>> amounts = cycleAmounts(items.stream().map(RecurringItem::getId).toList());
        YearMonth current = YearMonth.now(clock);
        return items.stream()
                .sorted(Comparator.comparing(RecurringItem::getName, String.CASE_INSENSITIVE_ORDER))
                .map(i -> toDto(i, amounts.getOrDefault(i.getId(), List.of()), current))
                .toList();
    }

    /** Số tiền các tháng tới theo mẫu lặp đang nhập, chưa lưu. */
    @Transactional(readOnly = true)
    public List<RecurringPreviewItemDTO> preview(RecurringPreviewRequest req) {
        YearMonth current = YearMonth.now(clock);
        YearMonth start = req.getStartMonth() != null ? YearMonth.parse(req.getStartMonth()) : current;
        AmountPattern p = new AmountPattern(req.getPatternType(),
                req.getPatternType() == RecurringPatternType.FIXED ? req.getFixedAmount() : null,
                start, req.getPatternType() == RecurringPatternType.CYCLIC ? req.getCycleAmounts() : List.of());
        YearMonth from = req.getFromMonth() != null ? YearMonth.parse(req.getFromMonth()) : current.plusMonths(1);
        int months = req.getMonths() != null ? req.getMonths() : 6;
        return RecurringAmountCalculator.preview(p, from, months).stream()
                .map(r -> new RecurringPreviewItemDTO(r.month(), r.amount(), r.cycleIndex()))
                .toList();
    }

    /* ===================== Ghi cấu hình ===================== */

    /** Tạo khoản định kỳ và xác định tháng đầu tiên có gợi ý. */
    public RecurringItemDTO create(RecurringItemRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        YearMonth current = YearMonth.now(clock);

        RecurringItem item = new RecurringItem();
        item.setId(UUID.randomUUID());
        item.setFamilyId(familyId);
        item.setActive(true);
        applyRequest(item, req, familyId, current);
        // research R3: tháng đầu tiên có gợi ý = max(tháng bắt đầu, tháng tạo); đặt một lần.
        YearMonth start = YearMonth.parse(item.getStartMonth());
        item.setFirstSuggestionMonth((start.isAfter(current) ? start : current).toString());
        item.setUpdatedAt(OffsetDateTime.now(clock));
        recurringRepo.save(item);
        List<Long> amounts = savePatterns(item.getId(), req);
        return toDto(item, amounts, current);
    }

    /** Sửa khoản định kỳ sau khi kiểm tra phiên bản. */
    public RecurringItemDTO update(UUID id, RecurringItemRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        RecurringItem item = load(id, familyId);
        if (req.getVersion() == null || !req.getVersion().equals(item.getVersion())) {
            throw new BusinessException("RECURRING_VERSION_CONFLICT",
                    "Mục \"" + item.getName() + "\" vừa được thay đổi ở nơi khác");
        }
        YearMonth current = YearMonth.now(clock);
        applyRequest(item, req, familyId, current);
        // FR-008: không tính lại first_suggestion_month; giao dịch đã ghi giữ nguyên.
        item.setUpdatedAt(OffsetDateTime.now(clock));
        recurringRepo.saveAndFlush(item);
        patternRepo.deleteByRecurringItemId(item.getId());
        List<Long> amounts = savePatterns(item.getId(), req);
        return toDto(item, amounts, current);
    }

    /** Tạm dừng gợi ý. */
    public RecurringItemDTO pause(UUID id) {
        return setActive(id, false);
    }

    /** Bật lại gợi ý. */
    public RecurringItemDTO resume(UUID id) {
        return setActive(id, true);
    }

    /** Mục chưa từng có giao dịch: xóa hẳn. Đã có: lưu trữ để giữ liên kết (research R8). */
    public RecurringDeleteResultDTO delete(UUID id) {
        UUID familyId = familyContext.getCurrentFamilyId();
        RecurringItem item = load(id, familyId);
        boolean hasTransactions = decisionRepo.existsByRecurringItemIdAndStatus(id, DecisionStatus.ACCEPTED)
                || transactionRepo.existsByRecurringItemId(id);
        if (hasTransactions) {
            item.setArchivedAt(OffsetDateTime.now(clock));
            item.setActive(false);
            item.setUpdatedAt(OffsetDateTime.now(clock));
            recurringRepo.save(item);
            return new RecurringDeleteResultDTO("ARCHIVED");
        }
        patternRepo.deleteByRecurringItemId(id);
        recurringRepo.delete(item); // recurring_decisions (SKIPPED) xóa theo ON DELETE CASCADE
        return new RecurringDeleteResultDTO("DELETED");
    }

    /* ===================== Dùng chung ===================== */

    /** Mẫu số tiền của mục (cycleAmounts theo thứ tự vị trí). */
    public static AmountPattern patternOf(RecurringItem item, List<Long> cycleAmounts) {
        YearMonth start = item.getStartMonth() != null ? YearMonth.parse(item.getStartMonth()) : null;
        return new AmountPattern(item.getPatternType(), item.getFixedAmount(), start, cycleAmounts);
    }

    /** Dữ liệu cũ hợp lệ? (chu kỳ khai báo phải khớp số dòng số tiền). */
    public static boolean isValid(RecurringItem item, List<Long> cycleAmounts) {
        if (item.getPatternType() == RecurringPatternType.CYCLIC
                && (item.getCycleLength() == null || item.getCycleLength() != cycleAmounts.size())) {
            return false;
        }
        return RecurringAmountCalculator.isValid(patternOf(item, cycleAmounts));
    }

    /** Số tiền theo chu kỳ của các mục, theo thứ tự vị trí. */
    @Transactional(readOnly = true)
    public Map<UUID, List<Long>> cycleAmounts(List<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        return patternRepo.findByRecurringItemIdIn(itemIds).stream()
                .sorted(Comparator.comparingInt(RecurringAmountPattern::getCycleIndex))
                .collect(Collectors.groupingBy(RecurringAmountPattern::getRecurringItemId,
                        Collectors.mapping(RecurringAmountPattern::getAmount, Collectors.toList())));
    }

    /* ===================== Nội bộ ===================== */

    /** Đổi trạng thái bật / tắt; khoản đã lưu trữ không bật lại được. */
    private RecurringItemDTO setActive(UUID id, boolean active) {
        UUID familyId = familyContext.getCurrentFamilyId();
        RecurringItem item = load(id, familyId);
        if (item.getArchivedAt() != null && active) {
            throw new BusinessException("RECURRING_NOT_FOUND", "Mục đã lưu trữ, không bật lại được");
        }
        item.setActive(active);
        item.setUpdatedAt(OffsetDateTime.now(clock));
        recurringRepo.save(item);
        List<Long> amounts = cycleAmounts(List.of(id)).getOrDefault(id, List.of());
        return toDto(item, amounts, YearMonth.now(clock));
    }

    /** Khoản định kỳ thuộc gia đình. */
    private RecurringItem load(UUID id, UUID familyId) {
        return recurringRepo.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> new BusinessException("RECURRING_NOT_FOUND", "Mục cố định không tồn tại: " + id));
    }

    /** Khoản định kỳ kèm số tiền chu kỳ và số tiền tháng này. */
    private RecurringItemDTO toDto(RecurringItem item, List<Long> cycleAmounts, YearMonth current) {
        RecurringItemDTO dto = mapper.toDto(item);
        dto.setCycleAmounts(item.getPatternType() == RecurringPatternType.CYCLIC ? cycleAmounts : List.of());
        boolean valid = isValid(item, cycleAmounts);
        dto.setInvalid(!valid);
        dto.setCurrentMonthAmount(valid
                ? RecurringAmountCalculator.amountFor(patternOf(item, cycleAmounts), current).orElse(null)
                : null);
        return dto;
    }

    /** Gán và kiểm tra các trường từ yêu cầu. */
    private void applyRequest(RecurringItem item, RecurringItemRequest req, UUID familyId, YearMonth current) {
        item.setName(req.getName().trim());
        item.setOwnerType(req.getOwnerType());
        item.setSuggestionDay(req.getSuggestionDay());
        item.setNote(blankToNull(req.getNote()));

        // Số tiền (FR-004, FR-005)
        item.setPatternType(req.getPatternType());
        if (req.getPatternType() == RecurringPatternType.FIXED) {
            item.setFixedAmount(req.getFixedAmount());
            item.setCycleLength(null);
            if (item.getStartMonth() == null) {
                item.setStartMonth(current.toString());
            }
        } else {
            item.setFixedAmount(null);
            item.setCycleLength(req.getCycleAmounts() == null ? 0 : req.getCycleAmounts().size());
            item.setStartMonth(req.getStartMonth());
        }
        RecurringAmountCalculator.validate(patternOf(item,
                req.getPatternType() == RecurringPatternType.CYCLIC ? req.getCycleAmounts() : List.of()));

        applyTargets(item, req, familyId);
    }

    /** Tài khoản / quỹ / khoản nợ theo loại (data-model §1a). */
    private void applyTargets(RecurringItem item, RecurringItemRequest req, UUID familyId) {
        item.setAccountFrom(null);
        item.setAccountTo(null);
        item.setFundId(null);
        item.setLiabilityId(null);
        switch (req.getKind()) {
            case INCOME -> {
                item.setType(TransactionType.INCOME);
                item.setAccountTo(requireAccount(req.getAccountTo(), familyId, "tài khoản nhận"));
            }
            case EXPENSE -> {
                item.setType(TransactionType.EXPENSE);
                item.setAccountFrom(requireAccount(req.getAccountFrom(), familyId, "tài khoản chi"));
            }
            case FUND -> {
                item.setType(TransactionType.TRANSFER);
                item.setAccountFrom(requireAccount(req.getAccountFrom(), familyId, "tài khoản chi"));
                item.setFundId(requireFund(req.getFundId(), familyId).getId());
            }
            case DEBT -> {
                item.setType(TransactionType.EXPENSE);
                Liability liability = requireLiability(req.getLiabilityId(), familyId);
                if (loanTermsRepo.findByLiabilityIdAndFamilyId(liability.getId(), familyId).isPresent()) {
                    throw new BusinessException("RECURRING_LOAN_NOT_ALLOWED",
                            "Khoản vay \"" + liability.getName() + "\" có lịch trả nợ: dùng gợi ý ở màn hình Quản lý nợ");
                }
                item.setLiabilityId(liability.getId());
                if (req.getDebtSource() == DebtSource.FUND) {
                    Fund fund = requireFund(req.getFundId(), familyId);
                    item.setFundId(fund.getId());
                    item.setAccountFrom(fund.getAccountId());
                } else if (req.getDebtSource() == DebtSource.ACCOUNT) {
                    item.setAccountFrom(requireAccount(req.getAccountFrom(), familyId, "tài khoản chi"));
                } else {
                    throw invalidTarget("Chọn trả nợ từ tài khoản hay từ quỹ");
                }
            }
        }
    }

    /** Tài khoản phải được chọn và thuộc gia đình. */
    private UUID requireAccount(UUID id, UUID familyId, String label) {
        if (id == null) {
            throw invalidTarget("Chưa chọn " + label);
        }
        Account a = accountRepo.findById(id).filter(x -> familyId.equals(x.getFamilyId()))
                .orElseThrow(() -> invalidTarget("Tài khoản không tồn tại"));
        return a.getId();
    }

    /** Quỹ phải được chọn và thuộc gia đình. */
    private Fund requireFund(UUID id, UUID familyId) {
        if (id == null) {
            throw invalidTarget("Chưa chọn quỹ");
        }
        return fundRepo.findById(id).filter(x -> familyId.equals(x.getFamilyId()))
                .orElseThrow(() -> invalidTarget("Quỹ không tồn tại"));
    }

    /** Khoản nợ phải được chọn và thuộc gia đình. */
    private Liability requireLiability(UUID id, UUID familyId) {
        if (id == null) {
            throw invalidTarget("Chưa chọn khoản nợ");
        }
        return liabilityRepo.findById(id).filter(x -> familyId.equals(x.getFamilyId()))
                .orElseThrow(() -> invalidTarget("Khoản nợ không tồn tại"));
    }

    /** Lưu số tiền từng tháng trong chu kỳ (chỉ kiểu CYCLIC). */
    private List<Long> savePatterns(UUID itemId, RecurringItemRequest req) {
        if (req.getPatternType() != RecurringPatternType.CYCLIC) {
            return List.of();
        }
        List<RecurringAmountPattern> rows = new ArrayList<>();
        List<Long> amounts = req.getCycleAmounts();
        for (int i = 0; i < amounts.size(); i++) {
            RecurringAmountPattern p = new RecurringAmountPattern();
            p.setId(UUID.randomUUID());
            p.setRecurringItemId(itemId);
            p.setCycleIndex(i + 1);
            p.setAmount(amounts.get(i));
            rows.add(p);
        }
        patternRepo.saveAll(rows);
        return List.copyOf(amounts);
    }

    /** Lỗi chọn sai tài khoản, quỹ hoặc khoản nợ. */
    private static BusinessException invalidTarget(String message) {
        return new BusinessException("RECURRING_INVALID_TARGET", message);
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
