package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.LoanPayment;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.AccountGroup;
import com.familyfinance.dto.advance.AdvanceItemsDTO;
import com.familyfinance.dto.advance.AdvanceRepayRequest;
import com.familyfinance.dto.advance.RepayLine;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.AdvanceAllocationRepo;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.ItemKey;
import com.familyfinance.service.advance.AdvanceService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.familyfinance.domain.enumtype.LiabilityMovementKind;
import com.familyfinance.domain.enumtype.LoanPaymentComponent;
import com.familyfinance.domain.enumtype.MovementSource;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.PrepayMode;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.LoanPaymentRepo;
import com.familyfinance.service.loan.LoanPaymentCommand;
import com.familyfinance.service.loan.LoanPaymentGroup;
import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.AdjustResultDTO;
import com.familyfinance.dto.AdjustmentItemDTO;
import com.familyfinance.dto.UndoAdjustmentRequest;
import com.familyfinance.dto.LedgerEntryDTO;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.mapper.LedgerEntryMapper;
import com.familyfinance.mapper.TransactionMapper;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.repository.LiabilityMovementRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * CỬA GHI DUY NHẤT của ứng dụng (spec 003 FR-001): mọi tạo / sửa / hủy / điều chỉnh giao dịch tiền
 * (kể cả trả nợ, định kỳ) và mọi biến động số gốc khoản nợ đều đi qua lớp này. Chỉ lớp này gọi
 * sp_save_transaction / sp_delete_transaction / sp_record_liability_movement (constitution,
 * nguyên tắc III); SingleWritePathTest kiểm tra điều này.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class TransactionService {

    private final TransactionRepo transactionRepo;
    private final LedgerEntryRepo ledgerEntryRepo;
    private final LiabilityMovementRepo liabilityMovementRepo;
    private final LiabilityRepo liabilityRepo;
    private final LoanPaymentRepo loanPaymentRepo;
    private final UserRepo userRepo;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final TransactionMapper transactionMapper;
    private final FamilyContext familyContext;
    private final EntityManager entityManager;
    private final com.familyfinance.repository.FundRepo fundRepo;
    private final AccountRepo accountRepo;
    private final AdvanceAllocationRepo advanceAllocationRepo;
    private final AdvanceService advanceService;
    private final ObjectMapper objectMapper;

    /** POST /api/transactions: tạo hoặc sửa từ người dùng đăng nhập. */
    public TransactionResponse save(TransactionRequest request) {
        Transaction tx = transactionMapper.toEntity(request);
        return toResponseWithWarnings(execute(tx, request.getRequestId(), request.getExpectedVersion()));
    }

    /** Ghi từ người dùng đăng nhập: family và người thực hiện lấy từ phiên đăng nhập. */
    public Transaction execute(Transaction tx, String requestId, Integer expectedVersion) {
        UUID familyId = familyContext.getCurrentFamilyId();
        if (tx.getFamilyId() != null && !tx.getFamilyId().equals(familyId)) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Giao dịch không thuộc gia đình hiện tại");
        }
        tx.setFamilyId(familyId);
        keepRecurringOrigin(tx, familyId);
        guardAdvanceRepayEdit(tx);
        return save(tx, familyContext.getCurrentUserId(), requestId, expectedVersion);
    }

    /**
     * 011 research R7 (FR-022): lần hoàn trả đã có phân bổ chọn không đổi được số tiền / loại / tài khoản / quỹ,
     * để phân bổ luôn khớp số tiền giao dịch. Sửa ghi chú, ngày, người chi và hủy vẫn được phép.
     */
    private void guardAdvanceRepayEdit(Transaction tx) {
        if (tx.getId() == null || !advanceAllocationRepo.existsByRepayTransactionId(tx.getId())) {
            return;
        }
        Transaction current = transactionRepo.findById(tx.getId()).orElse(null);
        if (current == null) {
            return;
        }
        boolean moneyChanged = current.getType() != tx.getType()
                || !Objects.equals(current.getAmount(), tx.getAmount())
                || !Objects.equals(current.getAccountFrom(), tx.getAccountFrom())
                || !Objects.equals(current.getAccountTo(), tx.getAccountTo())
                || !Objects.equals(current.getFundId(), tx.getFundId());
        if (moneyChanged) {
            throw advanceRepayImmutable();
        }
    }

    /** Lỗi khi sửa lần hoàn trả tạm ứng đã gắn phân bổ. */
    private static BusinessException advanceRepayImmutable() {
        return new BusinessException("ADVANCE_REPAY_IMMUTABLE",
                "Lần hoàn trả này đã gắn với các khoản tạm ứng; hãy hủy rồi hoàn trả lại");
    }

    /* ================= Hoàn trả tạm ứng theo từng giao dịch (spec 011) ================= */

    /**
     * POST /api/advances/{accountId}/repay (data-model §7). Một transaction:
     * <ol>
     *   <li>gửi lại cùng requestId → trả kết quả đã ghi, không kiểm tra lại, không ghi thêm (FR-013);</li>
     *   <li>kiểm tra tài khoản tạm ứng, nguồn (nhóm chi tiêu, đang mở) và số dư nguồn (FR-010);</li>
     *   <li>ghi TRANSFER nguồn → tạm ứng qua sp_save_transaction; fn_post_entry khóa dòng tài khoản tạm ứng tới khi
     *       commit, nên hai lần hoàn trả cùng tài khoản chạy lần lượt (research R3);</li>
     *   <li>tính lại trạng thái (không kể giao dịch vừa ghi) và kiểm tra từng dòng ≤ số còn lại (FR-014);</li>
     *   <li>ghi phân bổ chọn qua sp_record_advance_allocations (chốt chặn FR-004 trong DB).</li>
     * </ol>
     * Đây là nơi DUY NHẤT gọi advanceAllocationRepo.record (SingleWritePathTest).
     */
    public AdvanceItemsDTO recordAdvanceRepay(UUID advanceAccountId, AdvanceRepayRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account adv = advanceService.requireAdvanceAccount(familyId, advanceAccountId);
        String rid = blankToNull(req.getRequestId());
        String key = rid == null ? null : rid + ":ADV";

        if (key != null) {
            var existing = ledgerEntryRepo.findFirstByFamilyIdAndIdempotencyKey(familyId, key);
            if (existing.isPresent()) {
                Transaction done = reload(existing.get().getTransactionId());
                return withRepayTransaction(advanceService.items(advanceAccountId, AdvanceService.FILTER_OPEN), done);
            }
        }

        if (adv.getClosedAt() != null) {
            throw new BusinessException("ACCOUNT_CLOSED",
                    "Tài khoản \"" + adv.getName() + "\" đã đóng; hãy mở lại trước");
        }
        List<RepayLine> lines = req.getLines();
        Set<String> seen = new HashSet<>();
        long total = 0;
        for (RepayLine l : lines) {
            if (!seen.add(l.getItemType() + ":" + l.getItemId())) {
                throw new BusinessException("VALIDATION_ERROR", "Mỗi khoản chỉ được chọn một lần");
            }
            total = Math.addExact(total, l.getAmount());
        }

        Account from = accountRepo.findByIdAndFamilyId(req.getFromAccountId(), familyId)
                .filter(a -> AccountGroup.of(a.getType()) == AccountGroup.SPENDABLE)
                .filter(a -> a.getClosedAt() == null)
                .filter(a -> !a.getId().equals(advanceAccountId))
                .orElseThrow(() -> new BusinessException("ADVANCE_REPAY_SOURCE_INVALID",
                        "Chỉ hoàn trả được từ tài khoản chi tiêu đang mở"));
        long sourceBalance = accountRepo.ledgerBalance(from.getId());
        if (sourceBalance < total) {
            throw new BusinessException("ADVANCE_REPAY_INSUFFICIENT",
                    "Tài khoản \"" + from.getName() + "\" không đủ số dư",
                    Map.of("maxAmount", Math.max(0L, sourceBalance)));
        }

        Transaction t = new Transaction();
        t.setType(TransactionType.TRANSFER);
        t.setAmount(total);
        t.setAccountFrom(from.getId());
        t.setAccountTo(advanceAccountId);
        t.setOwnerType(OwnerType.FAMILY);
        t.setSource(TransactionSource.MANUAL);
        t.setDate(req.getDate());
        t.setClosingMonth(YearMonth.from(req.getDate()).toString());
        String note = blankToNull(req.getNote());
        t.setNote(note != null ? note : "Hoàn trả " + adv.getName() + ": " + lines.size() + " khoản");
        Transaction saved = execute(t, key, null);

        var state = advanceService.stateForUpdate(familyId, advanceAccountId, saved.getId());
        List<Map<String, Object>> changed = new ArrayList<>();
        for (RepayLine l : lines) {
            long remaining = state.result().remaining(new ItemKey(l.getItemType(), l.getItemId()));
            if (l.getAmount() > remaining) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("itemType", l.getItemType());
                c.put("itemId", l.getItemId());
                c.put("requested", l.getAmount());
                c.put("remaining", remaining);
                changed.add(c);
            }
        }
        if (!changed.isEmpty()) {
            throw new BusinessException("ADVANCE_ITEM_CHANGED",
                    "Một số khoản vừa thay đổi hoặc vượt số còn lại; hãy tải lại", Map.of("items", changed));
        }

        String json;
        try {
            json = objectMapper.writeValueAsString(lines);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không ghi được danh sách dòng hoàn trả", e);
        }
        advanceAllocationRepo.record(familyId, advanceAccountId, saved.getId(), json, familyContext.getCurrentUserId());

        AdvanceItemsDTO dto = advanceService.toItemsDTO(
                advanceService.stateForUpdate(familyId, advanceAccountId, null), AdvanceService.FILTER_OPEN);
        return withRepayTransaction(dto, saved);
    }

    /** Gắn giao dịch hoàn trả vừa ghi vào kết quả. */
    private static AdvanceItemsDTO withRepayTransaction(AdvanceItemsDTO dto, Transaction t) {
        dto.setTransaction(new AdvanceItemsDTO.RepayTransaction(t.getId(), t.getAmount(), t.getDate(),
                t.getClosingMonth(), t.getVersion()));
        dto.setWarnings(List.of());
        return dto;
    }

    /**
     * 005 FR-022: sửa giao dịch cố định qua form thường (gửi source MANUAL / không gửi) vẫn giữ nguồn
     * RECURRING; liên kết mục được giữ khi không đổi tháng hạch toán (tránh chiếm chỗ tháng khác trong
     * uq_tx_recurring_active).
     */
    private void keepRecurringOrigin(Transaction tx, UUID familyId) {
        if (tx.getId() == null || (tx.getSource() != null && tx.getSource() != TransactionSource.MANUAL)) {
            return;
        }
        transactionRepo.findById(tx.getId())
                .filter(e -> familyId.equals(e.getFamilyId()) && e.getSource() == TransactionSource.RECURRING)
                .ifPresent(e -> {
                    tx.setSource(TransactionSource.RECURRING);
                    if (tx.getRecurringItemId() == null && Objects.equals(e.getClosingMonth(), tx.getClosingMonth())) {
                        tx.setRecurringItemId(e.getRecurringItemId());
                    }
                });
    }

    /** Ghi từ tác vụ hệ thống (giao dịch định kỳ): không có người đăng nhập. */
    public Transaction executeAsSystem(Transaction tx, String idempotencyKey) {
        return save(tx, null, idempotencyKey, null);
    }

    /** Khóa chống trùng đã được ghi chưa (dùng để bỏ qua xử lý phụ, ví dụ cập nhật khoản nợ). */
    @Transactional(readOnly = true)
    public boolean alreadyRecorded(UUID familyId, String idempotencyKey) {
        return idempotencyKey != null && ledgerEntryRepo.existsByFamilyIdAndIdempotencyKey(familyId, idempotencyKey);
    }

    /** Cửa ghi giao dịch duy nhất: kiểm tra yêu cầu lặp rồi gọi sp_save_transaction. */
    private Transaction save(Transaction tx, UUID actor, String idempotencyKey, Integer expectedVersion) {
        idempotencyKey = blankToNull(idempotencyKey);
        if (idempotencyKey != null) {
            // Gửi lại cùng một yêu cầu: trả về giao dịch đã ghi, không ghi thêm.
            var existing = ledgerEntryRepo.findFirstByFamilyIdAndIdempotencyKey(tx.getFamilyId(), idempotencyKey);
            if (existing.isPresent()) {
                return reload(existing.get().getTransactionId());
            }
        }
        if (tx.getId() == null) {
            tx.setId(UUID.randomUUID());
        }

        transactionRepo.saveTransaction(
                tx.getId(),
                tx.getType() != null ? tx.getType().name() : null,
                tx.getAmount(),
                tx.getAccountFrom(),
                tx.getAccountTo(),
                tx.getNote(),
                tx.getDate(),
                tx.getClosingMonth(),
                tx.getSource() != null ? tx.getSource().name() : null,
                tx.getFamilyId(),
                tx.getOwnerType() != null ? tx.getOwnerType().name() : null,
                tx.getFundId(),
                tx.getLiabilityId(),
                tx.getRecurringItemId(),
                actor,
                idempotencyKey,
                expectedVersion,
                null,
                null
        );

        return reload(tx.getId());
    }

    /** Hủy giao dịch: bút toán đảo + VOIDED. expectedVersion (tùy chọn) phát hiện sửa/xóa đồng thời. */
    public void delete(UUID id, Integer expectedVersion) {
        transactionRepo.deleteTransaction(
                id,
                familyContext.getCurrentUserId(),
                expectedVersion,
                null,
                familyContext.getCurrentFamilyId());
    }

    /**
     * Điều chỉnh giao dịch thuộc kỳ đã khóa (US4): ghi ADJUSTMENT đảo (và ADJUSTMENT thay thế nếu có
     * replacement) vào tháng đang mở; giao dịch gốc -> VOIDED. Nếu giao dịch liên quan một khoản nợ,
     * số nợ còn lại được hoàn cho phần đảo và trừ lại cho phần thay thế (T081).
     */
    public AdjustResultDTO adjust(UUID id, AdjustRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        UUID actor = familyContext.getCurrentUserId();
        String key = blankToNull(req.getRequestId());

        if (key != null) {
            var existing = ledgerEntryRepo.findFirstByFamilyIdAndIdempotencyKey(familyId, key);
            if (existing.isPresent()) {
                UUID recorded = existing.get().getTransactionId();
                Transaction replacement = recorded.equals(id) ? null : reload(recorded);
                return result(reload(id), replacement);
            }
        }

        Transaction original = transactionRepo.findById(id)
                .filter(t -> t.getFamilyId().equals(familyId))
                .orElseThrow(() -> new BusinessException("TX_NOT_FOUND", "Giao dịch không tồn tại: " + id));

        TransactionRequest rep = req.getReplacement();
        // 011 R7: điều chỉnh "hủy" vẫn được; điều chỉnh có thay thế một lần hoàn trả có phân bổ chọn thì không.
        if (rep != null && advanceAllocationRepo.existsByRepayTransactionId(id)) {
            throw advanceRepayImmutable();
        }
        UUID replacementId = UUID.randomUUID();

        transactionRepo.saveTransaction(
                replacementId,
                rep != null && rep.getType() != null ? rep.getType().name() : null,
                rep != null ? rep.getAmount() : null,
                rep != null ? rep.getAccountFrom() : null,
                rep != null ? rep.getAccountTo() : null,
                rep != null ? rep.getNote() : null,
                rep != null && rep.getDate() != null ? rep.getDate() : LocalDate.now(),
                req.getClosingMonth(),
                "ADJUSTMENT",
                familyId,
                rep != null && rep.getOwnerType() != null ? rep.getOwnerType().name() : null,
                rep != null ? rep.getFundId() : null,
                rep != null ? rep.getLiabilityId() : null,
                null,
                actor,
                key,
                req.getExpectedVersion(),
                id,
                req.getReason()
        );

        // Số nợ còn lại (nếu có khoản nợ) tự phản ánh qua trigger sổ cái (spec 003 FR-005, research R7).
        return result(reload(id), rep != null ? reload(replacementId) : null);
    }

    /**
     * 012: hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc {@code id}. Giao dịch thay thế (nếu còn) bị hủy,
     * giao dịch gốc được ghi lại vào tháng của bút toán điều chỉnh và trở lại ACTIVE; chỉ ghi thêm bút toán.
     * Kết quả: giao dịch gốc (ACTIVE) và giao dịch thay thế vừa hủy (null nếu không có).
     */
    public AdjustResultDTO undoAdjustment(UUID id, UndoAdjustmentRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        // Giao dịch thay thế còn hiệu lực trước khi hoàn tác (SP hủy đúng giao dịch này).
        Optional<UUID> replacement = transactionRepo
                .findFirstByAdjustsTransactionIdAndFamilyIdAndStatus(id, familyId, TransactionStatus.ACTIVE)
                .map(Transaction::getId);
        transactionRepo.undoAdjustment(id, familyId, familyContext.getCurrentUserId(), req.getReason(),
                blankToNull(req.getRequestId()), req.getExpectedVersion());
        return result(reload(id), replacement.map(this::reload).orElse(null));
    }

    /** 012: điều chỉnh kỳ trước đang hiệu lực ghi vào (hoặc có giao dịch thay thế thuộc) tháng {@code month}. */
    @Transactional(readOnly = true)
    public List<AdjustmentItemDTO> liveAdjustments(String month) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<TransactionRepo.LiveAdjustmentRow> rows = transactionRepo.findLiveAdjustments(familyId, month);
        Map<UUID, String> names = userRepo.usernamesInFamily(familyId, rows.stream()
                .map(TransactionRepo.LiveAdjustmentRow::getAdjustedBy).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return rows.stream().map(r -> {
            AdjustmentItemDTO d = new AdjustmentItemDTO();
            d.setOriginalId(r.getOriginalId());
            d.setOriginalMonth(r.getOriginalMonth());
            d.setOriginalDate(r.getOriginalDate());
            d.setType(r.getType());
            d.setAmount(r.getAmount());
            d.setNote(r.getNote());
            d.setOriginalVersion(r.getOriginalVersion());
            d.setAdjustmentMonth(r.getAdjustmentMonth());
            d.setReason(r.getReason());
            d.setAdjustedAt(r.getAdjustedAt());
            d.setAdjustedBy(r.getAdjustedBy());
            d.setAdjustedByName(r.getAdjustedBy() != null ? names.get(r.getAdjustedBy()) : null);
            d.setReplacementId(r.getReplacementId());
            d.setReplacementAmount(r.getReplacementAmount());
            d.setReplacementNote(r.getReplacementNote());
            d.setReplacementMonth(r.getReplacementMonth());
            d.setReplacementDate(r.getReplacementDate());
            d.setUndoable(Boolean.TRUE.equals(r.getUndoable()));
            return d;
        }).toList();
    }

    /** Giao dịch đang hiệu lực đi ra từ tài khoản, chỉ của gia đình hiện tại. */
    @Transactional(readOnly = true)
    public List<TransactionResponse> findByAccountFrom(UUID id) {
        UUID familyId = familyContext.getCurrentFamilyId();
        return transactionMapper.toResponses(
                transactionRepo.findByAccountFromAndStatus(id, TransactionStatus.ACTIVE).stream()
                        .filter(t -> t.getFamilyId().equals(familyId))
                        .toList());
    }

    /** Lịch sử bút toán (gốc, đảo, thay thế, điều chỉnh) của một giao dịch thuộc family hiện tại. */
    @Transactional(readOnly = true)
    public List<LedgerEntryDTO> history(UUID transactionId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<LedgerEntryDTO> dtos = ledgerEntryMapper.toDtos(
                ledgerEntryRepo.findByTransactionIdAndFamilyIdOrderByCreatedAtAsc(transactionId, familyId));
        // Người thực hiện từng bút toán (FR-005, SC-002); null = hệ thống / chuyển đổi.
        Map<UUID, String> names = userRepo.usernamesInFamily(familyId, dtos.stream()
                .map(LedgerEntryDTO::getCreatedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        dtos.forEach(d -> d.setCreatedByName(d.getCreatedBy() != null ? names.get(d.getCreatedBy()) : null));
        return dtos;
    }

    /**
     * Đọc lại bản chiếu sau khi stored procedure ghi: flush thay đổi đang chờ rồi xóa
     * persistence context để không trả về entity cũ trong bộ nhớ.
     */
    public Transaction reload(UUID id) {
        entityManager.flush();
        entityManager.clear();
        return transactionRepo.findById(id)
                .orElseThrow(() -> new BusinessException("TX_NOT_FOUND", "Giao dịch không tồn tại: " + id));
    }

    /** Giao dịch dạng trả về cho giao diện. */
    public TransactionResponse toResponse(Transaction tx) {
        return transactionMapper.toResponse(tx);
    }

    /**
     * 007 (FR-035a, research R5): response của một thao tác ghi, kèm cảnh báo FUND_NEGATIVE khi khoản chi
     * gắn quỹ làm quỹ âm. Không chặn ghi; chỉ dùng cho luồng có người dùng thao tác.
     */
    public TransactionResponse toResponseWithWarnings(Transaction tx) {
        TransactionResponse r = transactionMapper.toResponse(tx);
        if (tx.getFundId() != null && tx.getType() == com.familyfinance.domain.enumtype.TransactionType.EXPENSE
                && tx.getStatus() != com.familyfinance.domain.enumtype.TransactionStatus.VOIDED) {
            long balance = fundRepo.balance(tx.getFundId());
            if (balance < 0) {
                String name = fundRepo.findById(tx.getFundId()).map(com.familyfinance.domain.entity.Fund::getName)
                        .orElse(null);
                r.setWarnings(java.util.List.of(
                        new com.familyfinance.dto.WarningDTO("FUND_NEGATIVE", tx.getFundId(), name, balance)));
            }
        }
        return r;
    }

    /* ================= Biến động số gốc khoản nợ (spec 003, research R1/R5) ================= */

    /**
     * Ghi một biến động số gốc khoản nợ từ người dùng đăng nhập (gắn / gỡ đơn).
     * Đây là nơi DUY NHẤT gọi sp_record_liability_movement. Khoản nợ phải thuộc gia đình hiện tại;
     * gỡ làm số còn lại âm -> LIABILITY_OVERPAID (kiểm trong DB, cùng transaction).
     */
    public void recordLiabilityMovement(UUID liabilityId, LiabilityMovementKind kind, long amount,
                                        String effectiveMonth, Integer orderId, UUID reversesMovementId,
                                        String note) {
        liabilityMovementRepo.record(
                familyContext.getCurrentFamilyId(), liabilityId, kind.name(), amount, effectiveMonth,
                orderId, reversesMovementId, MovementSource.MANUAL.name(), note,
                familyContext.getCurrentUserId());
    }

    /** Biến động từ tác vụ hệ thống (tự gắn đơn từ email): không có người đăng nhập. */
    public void recordLiabilityMovementAsSystem(UUID familyId, UUID liabilityId, LiabilityMovementKind kind,
                                                long amount, String effectiveMonth, Integer orderId,
                                                UUID reversesMovementId, MovementSource source, String note) {
        liabilityMovementRepo.record(
                familyId, liabilityId, kind.name(), amount, effectiveMonth,
                orderId, reversesMovementId, source.name(), note, null);
    }

    /** Tạo khoản nợ mới (003 sp_create_liability) kèm biến động INITIAL_PRINCIPAL = principal. */
    public void createLiability(UUID id, String name, String creditorType, long principal, LocalDate startDate,
                                String note) {
        liabilityRepo.create(id, familyContext.getCurrentFamilyId(), name, creditorType, principal, startDate, note,
                familyContext.getCurrentUserId());
    }

    /* ================= Trả nợ vay có lịch (spec 004, research R3) ================= */

    /**
     * Một lần trả nợ vay = giao dịch gốc (EXPENSE + liability_id: trigger 003 trừ dư nợ, chặn trả vượt)
     * + giao dịch lãi (EXPENSE, không liability_id: chỉ tính vào chi), cùng một payment_group.
     * Đây là nơi DUY NHẤT gọi loanPaymentRepo.record. Gửi lại cùng requestId: trả về nhóm đã ghi.
     */
    public LoanPaymentGroup recordLoanPayment(LoanPaymentCommand cmd) {
        UUID familyId = familyContext.getCurrentFamilyId();
        String rid = blankToNull(cmd.requestId());
        Optional<LoanPaymentGroup> existing = existingGroup(familyId, rid, ":P", ":I");
        if (existing.isPresent()) {
            return existing.get();
        }
        UUID group = UUID.randomUUID();
        if (cmd.principal() > 0) {
            Transaction p = execute(loanTx(null, cmd.liabilityId(), cmd.principal(), principalNote(cmd), cmd),
                    key(rid, ":P"), null);
            loanPaymentRepo.record(p.getId(), cmd.liabilityId(), familyId, group,
                    LoanPaymentComponent.PRINCIPAL.name(), cmd.installmentNo(), null);
        }
        if (cmd.interest() > 0) {
            Transaction i = execute(loanTx(null, null, cmd.interest(), interestNote(cmd), cmd), key(rid, ":I"), null);
            loanPaymentRepo.record(i.getId(), cmd.liabilityId(), familyId, group,
                    LoanPaymentComponent.INTEREST.name(), cmd.installmentNo(), null);
        }
        return loadGroup(group, true);
    }

    /**
     * Sửa một lần trả nợ vay: từng giao dịch của nhóm được sửa (REVERSAL + REPLACEMENT) hoặc hủy khi
     * số mới = 0; phần chưa có mà số mới > 0 thì tạo mới trong cùng nhóm.
     */
    public LoanPaymentGroup updateLoanPayment(UUID paymentGroup, LoanPaymentCommand cmd,
                                              Integer expectedPrincipalVersion, Integer expectedInterestVersion) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<LoanPayment> rows = loanPaymentRepo.findByPaymentGroup(paymentGroup);
        if (rows.isEmpty()) {
            throw new BusinessException("TX_NOT_FOUND", "Không tìm thấy khoản trả nợ vay: " + paymentGroup);
        }
        for (LoanPayment r : rows) {
            if (!familyId.equals(r.getFamilyId())) {
                throw new BusinessException("TX_FAMILY_MISMATCH", "Khoản trả không thuộc gia đình hiện tại");
            }
            if (!r.getLiabilityId().equals(cmd.liabilityId()) || r.getComponent() == LoanPaymentComponent.PREPAYMENT) {
                throw new BusinessException("LOAN_PAYMENT_INVALID", "Khoản trả không thuộc kỳ của khoản vay này");
            }
        }
        String rid = blankToNull(cmd.requestId());
        upsertComponent(rows, LoanPaymentComponent.PRINCIPAL, paymentGroup, cmd, cmd.principal(),
                expectedPrincipalVersion, key(rid, ":P"));
        upsertComponent(rows, LoanPaymentComponent.INTEREST, paymentGroup, cmd, cmd.interest(),
                expectedInterestVersion, key(rid, ":I"));
        return loadGroup(paymentGroup, false);
    }

    /** Ghi mới, sửa hoặc hủy phần gốc / lãi của một lần trả nợ vay. */
    private void upsertComponent(List<LoanPayment> rows, LoanPaymentComponent component, UUID group,
                                 LoanPaymentCommand cmd, long amount, Integer expectedVersion, String key) {
        boolean principal = component == LoanPaymentComponent.PRINCIPAL;
        Optional<Transaction> active = rows.stream().filter(r -> r.getComponent() == component)
                .map(r -> transactionRepo.findById(r.getTransactionId()).orElse(null))
                .filter(t -> t != null && t.getStatus() == TransactionStatus.ACTIVE)
                .findFirst();
        String note = principal ? principalNote(cmd) : interestNote(cmd);
        UUID liability = principal ? cmd.liabilityId() : null;
        if (active.isPresent()) {
            if (amount > 0) {
                execute(loanTx(active.get().getId(), liability, amount, note, cmd), key, expectedVersion);
            } else {
                delete(active.get().getId(), expectedVersion);
            }
        } else if (amount > 0) {
            Transaction t = execute(loanTx(null, liability, amount, note, cmd), key, null);
            if (loanPaymentRepo.findByTransactionId(t.getId()).isEmpty()) {
                loanPaymentRepo.record(t.getId(), cmd.liabilityId(), familyContext.getCurrentFamilyId(), group,
                        component.name(), cmd.installmentNo(), null);
            }
        }
    }

    /** Hủy cả nhóm (gốc + lãi) của khoản trả nợ vay chứa transactionId. */
    public void voidLoanPaymentGroup(UUID transactionId, Integer expectedVersion) {
        LoanPayment row = loanPaymentRepo.findByTransactionId(transactionId)
                .orElseThrow(() -> new BusinessException("TX_NOT_FOUND", "Không phải khoản trả nợ vay: " + transactionId));
        if (!familyContext.getCurrentFamilyId().equals(row.getFamilyId())) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Khoản trả không thuộc gia đình hiện tại");
        }
        for (LoanPayment r : loanPaymentRepo.findByPaymentGroup(row.getPaymentGroup())) {
            Transaction t = transactionRepo.findById(r.getTransactionId()).orElse(null);
            if (t != null && t.getStatus() == TransactionStatus.ACTIVE) {
                delete(t.getId(), t.getId().equals(transactionId) ? expectedVersion : null);
            }
        }
    }

    /** Trả trước gốc (FR-013): một giao dịch gốc + liên kết PREPAYMENT. */
    public LoanPaymentGroup recordPrepayment(LoanPaymentCommand cmd, PrepayMode mode) {
        UUID familyId = familyContext.getCurrentFamilyId();
        String rid = blankToNull(cmd.requestId());
        Optional<LoanPaymentGroup> existing = existingGroup(familyId, rid, ":PP");
        if (existing.isPresent()) {
            return existing.get();
        }
        UUID group = UUID.randomUUID();
        String note = cmd.note() != null && !cmd.note().isBlank() ? cmd.note()
                : "Trả trước gốc vay " + Objects.toString(cmd.contractNo(), "");
        Transaction p = execute(loanTx(null, cmd.liabilityId(), cmd.principal(), note, cmd), key(rid, ":PP"), null);
        loanPaymentRepo.record(p.getId(), cmd.liabilityId(), familyId, group,
                LoanPaymentComponent.PREPAYMENT.name(), null, mode.name());
        return loadGroup(group, true);
    }

    /** Lần trả đã ghi với cùng requestId, nếu có. */
    private Optional<LoanPaymentGroup> existingGroup(UUID familyId, String rid, String... suffixes) {
        if (rid == null) {
            return Optional.empty();
        }
        for (String s : suffixes) {
            var entry = ledgerEntryRepo.findFirstByFamilyIdAndIdempotencyKey(familyId, rid + s);
            if (entry.isPresent()) {
                var row = loanPaymentRepo.findByTransactionId(entry.get().getTransactionId());
                if (row.isPresent()) {
                    return Optional.of(loadGroup(row.get().getPaymentGroup(), false));
                }
            }
        }
        return Optional.empty();
    }

    /** Đọc lại giao dịch gốc và lãi của một lần trả. */
    private LoanPaymentGroup loadGroup(UUID group, boolean created) {
        entityManager.flush();
        entityManager.clear();
        Transaction principal = null;
        Transaction interest = null;
        for (LoanPayment r : loanPaymentRepo.findByPaymentGroup(group)) {
            Transaction t = transactionRepo.findById(r.getTransactionId()).orElse(null);
            if (t == null) {
                continue;
            }
            boolean preferThis = t.getStatus() == TransactionStatus.ACTIVE;
            if (r.getComponent() == LoanPaymentComponent.INTEREST) {
                if (interest == null || preferThis) {
                    interest = t;
                }
            } else if (principal == null || preferThis) {
                principal = t;
            }
        }
        return new LoanPaymentGroup(group, principal, interest, created);
    }

    /** Dựng giao dịch chi cho phần gốc hoặc lãi. */
    private Transaction loanTx(UUID id, UUID liabilityId, long amount, String note, LoanPaymentCommand cmd) {
        Transaction tx = new Transaction();
        tx.setId(id);
        tx.setType(TransactionType.EXPENSE);
        tx.setAmount(amount);
        tx.setAccountFrom(cmd.accountFrom());
        tx.setFundId(cmd.fundId());
        tx.setDate(cmd.date());
        tx.setClosingMonth(cmd.closingMonth());
        tx.setNote(note);
        tx.setOwnerType(cmd.ownerType() != null ? cmd.ownerType() : OwnerType.FAMILY);
        tx.setSource(TransactionSource.MANUAL);
        tx.setLiabilityId(liabilityId);
        return tx;
    }

    /** Ghi chú của giao dịch trả gốc. */
    private static String principalNote(LoanPaymentCommand cmd) {
        if (cmd.note() != null && !cmd.note().isBlank()) {
            return cmd.note();
        }
        return "Trả gốc vay " + Objects.toString(cmd.contractNo(), "") + " kỳ " + cmd.installmentNo();
    }

    /** Ghi chú của giao dịch trả lãi. */
    private static String interestNote(LoanPaymentCommand cmd) {
        return "Lãi vay " + Objects.toString(cmd.contractNo(), "") + " kỳ " + cmd.installmentNo();
    }

    /** Khóa chống trùng cho từng phần của yêu cầu. */
    private static String key(String rid, String suffix) {
        return rid == null ? null : rid + suffix;
    }

    /** Kết quả điều chỉnh: giao dịch gốc và giao dịch thay thế. */
    private AdjustResultDTO result(Transaction original, Transaction replacement) {
        return new AdjustResultDTO(
                transactionMapper.toResponse(original),
                replacement != null ? transactionMapper.toResponse(replacement) : null);
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
