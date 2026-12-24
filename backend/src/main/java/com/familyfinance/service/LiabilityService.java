package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.LedgerEntry;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.domain.entity.LiabilityMovement;
import com.familyfinance.domain.entity.LoanPayment;
import com.familyfinance.domain.entity.LoanTermChange;
import com.familyfinance.domain.entity.LoanTerms;
import com.familyfinance.domain.entity.Order;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.LiabilityMovementKind;
import com.familyfinance.domain.enumtype.LoanPaymentComponent;
import com.familyfinance.domain.enumtype.MovementSource;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.LiabilityHistoryDTO;
import com.familyfinance.dto.LiabilityHistoryItemDTO;
import com.familyfinance.dto.LiabilityResponse;
import com.familyfinance.dto.OrderSettlement;
import com.familyfinance.dto.PayLiabilityRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.mapper.LiabilityMapper;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.repository.LiabilityMovementRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.LoanPaymentRepo;
import com.familyfinance.repository.LoanTermChangeRepo;
import com.familyfinance.repository.LoanTermsRepo;
import com.familyfinance.repository.OrderRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Khoản nợ: CHỈ điều phối, không tự ghi tiền hay số nợ (spec 003 FR-001, FR-004).
 * <ul>
 *   <li>Trả / sửa / xóa khoản trả nợ → {@link TransactionService} (chống trùng, khóa kỳ, gia đình,
 *       số dư âm, sửa đồng thời, lịch sử đều ở cửa ghi chung).</li>
 *   <li>Gắn / gỡ đơn → biến động số gốc qua {@link TransactionService#recordLiabilityMovement}.</li>
 *   <li>Số gốc, số còn lại, trạng thái là giá trị tính ra; trả vượt / gỡ làm âm bị DB từ chối
 *       ({@code LIABILITY_OVERPAID}) trong cùng transaction.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LiabilityService {

    private final LiabilityRepo liabilityRepo;
    private final LiabilityMovementRepo movementRepo;
    private final LedgerEntryRepo ledgerEntryRepo;
    private final TransactionRepo transactionRepo;
    private final OrderRepo orderRepo;
    private final UserRepo userRepo;
    private final TransactionService transactionService;
    private final LiabilityMapper liabilityMapper;
    private final LoanTermsRepo loanTermsRepo;
    private final LoanPaymentRepo loanPaymentRepo;
    private final LoanTermChangeRepo loanTermChangeRepo;
    private final FamilyContext familyContext;
    private final OrderSettlementService orderSettlementService;

    /* ======================= Trả nợ (US1) ======================= */

    /** Trả nợ: ghi giao dịch gắn với khoản nợ, sổ cái tự giảm số còn lại. */
    @Transactional
    public TransactionResponse pay(UUID liabilityId, PayLiabilityRequest req) {
        Transaction tx = paymentTx(null, liabilityId, req);
        return transactionService.toResponseWithWarnings(transactionService.execute(tx, req.getRequestId(), null));
    }

    /** Sửa khoản trả nợ đã ghi, giữ nguyên khoản nợ của nó. */
    @Transactional
    public TransactionResponse updatePayment(UUID liabilityId, PayLiabilityRequest req) {
        if (req.getTransactionId() == null) {
            throw new BusinessException("VALIDATION_ERROR", "transactionId: Thiếu giao dịch trả nợ cần sửa");
        }
        // Đọc (không ghi) để giữ khoản nợ của khoản trả đang sửa.
        Transaction old = requirePayment(req.getTransactionId());
        Transaction tx = paymentTx(req.getTransactionId(), old.getLiabilityId(), req);
        return transactionService.toResponseWithWarnings(
                transactionService.execute(tx, req.getRequestId(), req.getExpectedVersion()));
    }

    /** id = transactionId của khoản trả nợ. Số nợ tự hoàn qua sổ cái. */
    @Transactional
    public void deletePayment(UUID transactionId, Integer expectedVersion) {
        // Khoản trả nợ vay có lịch (004): hủy cả nhóm gốc + lãi.
        if (loanPaymentRepo.findByTransactionId(transactionId).isPresent()) {
            transactionService.voidLoanPaymentGroup(transactionId, expectedVersion);
            return;
        }
        requirePayment(transactionId);
        transactionService.delete(transactionId, expectedVersion);
    }

    /** Dựng giao dịch trả nợ từ yêu cầu. */
    private Transaction paymentTx(UUID id, UUID liabilityId, PayLiabilityRequest req) {
        Transaction tx = new Transaction();
        tx.setId(id);
        tx.setFamilyId(req.getFamilyId());
        tx.setType(TransactionType.valueOf(req.getType()));
        tx.setAmount(req.getAmount());
        tx.setAccountFrom(req.getAccountFrom());
        tx.setFundId(req.getFundId());
        tx.setDate(req.getDate());
        tx.setClosingMonth(req.getClosingMonth());
        tx.setNote(req.getNote());
        tx.setOwnerType(req.getOwnerType() != null ? OwnerType.valueOf(req.getOwnerType()) : null);
        tx.setSource(TransactionSource.MANUAL);
        tx.setLiabilityId(liabilityId);
        return tx;
    }

    /** Giao dịch phải tồn tại, thuộc gia đình và gắn với khoản nợ. */
    private Transaction requirePayment(UUID transactionId) {
        Transaction tx = transactionRepo.findById(transactionId)
                .orElseThrow(() -> new BusinessException("TX_NOT_FOUND", "Giao dịch không tồn tại: " + transactionId));
        if (!familyContext.getCurrentFamilyId().equals(tx.getFamilyId())) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Giao dịch không thuộc gia đình hiện tại");
        }
        if (tx.getLiabilityId() == null) {
            throw new IllegalArgumentException("Transaction không liên kết với liability");
        }
        return tx;
    }

    /* ======================= Thêm / sửa khoản nợ không lịch (007 US3) ======================= */

    /**
     * POST /api/liabilities: khoản nợ không lịch (sp_create_liability, biến động INITIAL_PRINCIPAL). Chỉ ghi số
     * nợ, không ghi tiền vào tài khoản (FR-025). Gửi lại cùng requestId: id suy ra giống nhau, không tạo lại.
     */
    @Transactional
    public LiabilityResponse create(com.familyfinance.dto.LiabilityCreateRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        String rid = req.getRequestId() == null || req.getRequestId().isBlank() ? null : req.getRequestId().trim();
        UUID id = rid != null
                ? UUID.nameUUIDFromBytes(("liability:" + familyId + ":" + rid)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                : UUID.randomUUID();
        if (!liabilityRepo.existsById(id)) {
            String note = req.getNote() == null || req.getNote().isBlank() ? null : req.getNote().trim();
            transactionService.createLiability(id, req.getName().trim(), req.getCreditorType(), req.getAmount(),
                    req.getStartDate(), note);
            if (req.getDueDate() != null) {
                liabilityRepo.updateInfo(id, familyId, req.getName().trim(), note, req.getDueDate(), 1);
            }
        }
        return responseOf(id);
    }

    /** PUT /api/liabilities/{id}: tên, ghi chú, ngày hẹn trả, đơn vị cho vay; không đổi số tiền (FR-026). */
    @Transactional
    public LiabilityResponse update(UUID id, com.familyfinance.dto.LiabilityUpdateRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        requireOwnLiability(id);
        String note = req.getNote() == null || req.getNote().isBlank() ? null : req.getNote().trim();
        int n = liabilityRepo.updateInfo(id, familyId, req.getName().trim(), note, req.getDueDate(), req.getVersion());
        if (n == 0) {
            throw new BusinessException("LIABILITY_VERSION_CONFLICT",
                    "Khoản nợ đã thay đổi bởi người khác; hãy tải lại");
        }
        if (req.getLender() != null) {
            liabilityRepo.updateLender(id, familyId, req.getLender().isBlank() ? null : req.getLender().trim());
        }
        return responseOf(id);
    }

    /** Khoản nợ dạng trả về cho giao diện. */
    private LiabilityResponse responseOf(UUID id) {
        return listForCurrentFamily().stream().filter(r -> id.equals(r.getId())).findFirst()
                .orElseThrow(() -> new BusinessException("LIABILITY_NOT_FOUND", "Không tìm thấy khoản nợ"));
    }

    /* ======================= Đọc (US2) ======================= */

    /** Khoản nợ của gia đình đăng nhập, số liệu tính ra (FR-004, FR-007, FR-012). */
    @Transactional(readOnly = true)
    public List<LiabilityResponse> listForCurrentFamily() {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<Liability> liabilities = liabilityRepo.findByFamilyId(familyId);
        Map<UUID, long[]> derived = derived(liabilities.stream().map(Liability::getId).toList());
        Set<UUID> withTerms = loanTermsRepo.findByFamilyId(familyId).stream()
                .map(LoanTerms::getLiabilityId).collect(Collectors.toSet());
        return liabilities.stream().map(l -> {
            LiabilityResponse r = liabilityMapper.toResponse(l);
            long[] d = derived.getOrDefault(l.getId(), new long[]{0, 0});
            r.setPrincipalAmount(d[0]);
            r.setRemainingAmount(d[1]);
            r.setStatus(LiabilityStatusRule.of(d[0], d[1]));
            r.setHasLoanTerms(withTerms.contains(l.getId()));
            return r;
        }).toList();
    }

    /** Bảng tra số gốc và số còn lại tính từ sổ cái theo mã khoản nợ. */
    private Map<UUID, long[]> derived(List<UUID> ids) {
        Map<UUID, long[]> map = new HashMap<>();
        if (ids.isEmpty()) {
            return map;
        }
        for (Object[] row : liabilityRepo.derivedAmounts(ids)) {
            map.put((UUID) row[0], new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
        }
        return map;
    }

    /** Lịch sử đầy đủ: biến động số gốc + bút toán trả nợ (kể cả đảo), sắp theo thời điểm (FR-010). */
    @Transactional(readOnly = true)
    public LiabilityHistoryDTO history(UUID liabilityId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        requireOwnLiability(liabilityId);

        List<LiabilityHistoryItemDTO> items = new ArrayList<>();
        for (LiabilityMovement m : movementRepo.findByLiabilityIdOrderByCreatedAtAsc(liabilityId)) {
            LiabilityHistoryItemDTO i = new LiabilityHistoryItemDTO();
            i.setSource("MOVEMENT");
            i.setKind(m.getKind().name());
            i.setAmount(m.getAmount());
            i.setEffectiveMonth(m.getEffectiveMonth());
            i.setOrderId(m.getOrderId());
            i.setOrigin(m.getSource() != null ? m.getSource().name() : null);
            i.setNote(m.getNote());
            i.setCreatedBy(m.getCreatedBy());
            i.setCreatedAt(m.getCreatedAt());
            items.add(i);
        }
        // Khoản vay có lịch (004): thành phần gốc / lãi / trả trước của từng giao dịch.
        Map<UUID, LoanPayment> loanRows = loanPaymentRepo.findByLiabilityId(liabilityId).stream()
                .collect(Collectors.toMap(LoanPayment::getTransactionId, p -> p));
        long paid = 0;
        for (LedgerEntry e : ledgerEntryRepo.findByLiabilityIdAndFamilyIdOrderByCreatedAtAsc(liabilityId, familyId)) {
            if (!"EXPENSE".equals(e.getType()) && !"TRANSFER".equals(e.getType())) {
                continue;
            }
            long signedPaid = e.getReversesEntryId() != null ? -e.getAmount() : e.getAmount();
            paid += signedPaid;
            LiabilityHistoryItemDTO i = new LiabilityHistoryItemDTO();
            i.setSource("PAYMENT");
            i.setKind(e.getKind().name());
            i.setAmount(-signedPaid);   // ảnh hưởng lên số còn lại
            i.setClosingMonth(e.getClosingMonth());
            i.setTransactionId(e.getTransactionId());
            i.setNote(e.getReason() != null ? e.getReason() : e.getNote());
            i.setCreatedBy(e.getCreatedBy());
            i.setCreatedAt(e.getCreatedAt());
            LoanPayment lp = loanRows.get(e.getTransactionId());
            if (lp != null) {
                i.setComponent(lp.getComponent().name());
                i.setInstallmentNo(lp.getInstallmentNo());
            }
            items.add(i);
        }
        // Phần lãi: không chạm số còn lại (amount = 0), kèm interestAmount có dấu.
        for (LoanPayment lp : loanRows.values()) {
            if (lp.getComponent() != LoanPaymentComponent.INTEREST) {
                continue;
            }
            for (LedgerEntry e : ledgerEntryRepo.findByTransactionIdAndFamilyIdOrderByCreatedAtAsc(lp.getTransactionId(), familyId)) {
                LiabilityHistoryItemDTO i = new LiabilityHistoryItemDTO();
                i.setSource("PAYMENT");
                i.setKind(e.getKind().name());
                i.setAmount(0);
                i.setInterestAmount(e.getReversesEntryId() != null ? -e.getAmount() : e.getAmount());
                i.setComponent(LoanPaymentComponent.INTEREST.name());
                i.setInstallmentNo(lp.getInstallmentNo());
                i.setClosingMonth(e.getClosingMonth());
                i.setTransactionId(lp.getTransactionId());
                i.setNote(e.getReason() != null ? e.getReason() : e.getNote());
                i.setCreatedBy(e.getCreatedBy());
                i.setCreatedAt(e.getCreatedAt());
                items.add(i);
            }
        }
        // Đổi lãi suất / gốc mỗi kỳ.
        for (LoanTermChange c : loanTermChangeRepo.findByLiabilityIdOrderByEffectiveDateAscCreatedAtAsc(liabilityId)) {
            LiabilityHistoryItemDTO i = new LiabilityHistoryItemDTO();
            i.setSource("TERM_CHANGE");
            i.setKind(c.getKind().name());
            i.setAmount(0);
            i.setTermValue(c.getValue());
            i.setEffectiveDate(c.getEffectiveDate());
            i.setOrigin(c.getSource().name());
            i.setNote(c.getReason());
            i.setCreatedBy(c.getCreatedBy());
            i.setCreatedAt(c.getCreatedAt());
            items.add(i);
        }
        items.sort(Comparator.comparing(LiabilityHistoryItemDTO::getCreatedAt,
                Comparator.nullsFirst(Comparator.naturalOrder())));

        Map<UUID, String> names = userRepo.usernamesInFamily(familyId, items.stream()
                .map(LiabilityHistoryItemDTO::getCreatedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        items.forEach(i -> i.setCreatedByName(i.getCreatedBy() != null ? names.get(i.getCreatedBy()) : null));

        long principal = items.stream().filter(i -> "MOVEMENT".equals(i.getSource()))
                .mapToLong(LiabilityHistoryItemDTO::getAmount).sum();
        long remaining = principal - paid;
        return new LiabilityHistoryDTO(liabilityId, principal, paid, remaining,
                LiabilityStatusRule.of(principal, remaining), items);
    }

    /* ======================= Gắn / gỡ đơn (US3) ======================= */

    /** Gắn nhiều đơn mua trả sau vào khoản nợ, tăng số nợ tương ứng. */
    @Transactional
    public void attachMultiple(UUID liabilityId, List<Integer> orderIds) {
        Liability liability = requireOwnLiability(liabilityId);
        List<Order> orders = orderRepo.findAllById(orderIds);
        if (orders.size() != orderIds.size()) {
            throw new IllegalArgumentException("Có order không tồn tại");
        }
        for (Order order : orders) {
            attach(order, liability, MovementSource.MANUAL);
        }
    }

    /** Gỡ nhiều đơn khỏi khoản nợ, giảm số nợ tương ứng. */
    @Transactional
    public void detachMultiple(List<Integer> orderIds) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<Order> orders = orderRepo.findAllById(orderIds);

        UUID liabilityId = null;
        for (Order order : orders) {
            if (order.getLiability() == null) {
                continue;
            }
            if (!familyId.equals(order.getFamilyId())) {
                throw new BusinessException("TX_FAMILY_MISMATCH", "Đơn hàng không thuộc gia đình hiện tại");
            }
            if (liabilityId == null) {
                liabilityId = order.getLiability().getId();
            } else if (!liabilityId.equals(order.getLiability().getId())) {
                throw new IllegalArgumentException("Orders không cùng liability");
            }
        }
        if (liabilityId != null) {
            rejectLockedOrders(familyId, liabilityId, orders);
        }

        for (Order order : orders) {
            if (order.getLiability() == null) {
                continue;
            }
            UUID current = liabilityId;
            LiabilityMovement attach = movementRepo
                    .findFirstByLiabilityIdAndOrderIdAndKindOrderByCreatedAtDesc(current, order.getId(),
                            LiabilityMovementKind.ORDER_ATTACH)
                    .filter(a -> !movementRepo.existsByReversesMovementId(a.getId()))
                    .orElseThrow(() -> new BusinessException("LEDGER_MISSING",
                            "Không tìm thấy biến động gắn đơn " + order.getId()
                                    + " (chưa chạy 003_liability_migration.sql?)"));

            transactionService.recordLiabilityMovement(current, LiabilityMovementKind.ORDER_DETACH,
                    -attach.getAmount(), YearMonth.now().toString(), order.getId(), attach.getId(),
                    "Gỡ đơn " + label(order));
            order.setLiability(null);
        }
        orderRepo.saveAll(orders);
    }

    /**
     * Đơn đã được trả đủ bằng tiền của tháng đã chốt không được gỡ / chuyển khoản nợ (spec 006
     * FR-002, FR-003). Cả lô bị từ chối trước khi ghi bất kỳ biến động nào.
     */
    private void rejectLockedOrders(UUID familyId, UUID liabilityId, List<Order> orders) {
        liabilityRepo.findByIdForUpdate(liabilityId);
        Map<Integer, OrderSettlement> settlements = orderSettlementService.forLiability(familyId, liabilityId);
        for (Order order : orders) {
            OrderSettlement s = settlements.get(order.getId());
            if (s != null && s.locked()) {
                YearMonth m = YearMonth.parse(s.lockedMonth());
                throw new BusinessException("ORDER_LOCKED", String.format(
                        "Đơn #%d đã thanh toán trong tháng %02d/%d đã chốt, không thể gỡ hoặc chuyển khoản nợ",
                        order.getId(), m.getMonthValue(), m.getYear()));
            }
        }
    }

    /** Tự gắn đơn từ email (GmailScheduler): không có người đăng nhập, family lấy từ đơn hàng. */
    @Transactional
    public void autoAttach(Order order, UUID liabilityId) {
        if (order.getLiability() != null) {
            return;
        }
        Liability liability = liabilityRepo.findById(liabilityId)
                .orElseThrow(() -> new BusinessException("LIABILITY_NOT_FOUND", "Khoản nợ không tồn tại: " + liabilityId));
        attach(order, liability, MovementSource.AUTO_EMAIL);
    }

    /** Kiểm tra và gắn một đơn, ghi biến động ORDER_ATTACH. */
    private void attach(Order order, Liability liability, MovementSource source) {
        if (order.getLiability() != null) {
            throw new BusinessException("ORDER_ALREADY_ATTACHED", "Order " + order.getId() + " đã có liability");
        }
        if (!liability.getFamilyId().equals(order.getFamilyId())) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Đơn hàng và khoản nợ không cùng gia đình");
        }
        long amount = order.getTotalPayment() == null ? 0L : order.getTotalPayment();
        if (amount <= 0) {
            throw new IllegalArgumentException("Order " + order.getId() + " invalid amount");
        }

        order.setLiability(liability);
        orderRepo.save(order);

        LocalDateTime when = order.getOrderDate() != null ? order.getOrderDate() : LocalDateTime.now();
        String month = YearMonth.from(when).toString();
        String note = "Gắn đơn " + label(order);
        if (source == MovementSource.MANUAL) {
            transactionService.recordLiabilityMovement(liability.getId(), LiabilityMovementKind.ORDER_ATTACH,
                    amount, month, order.getId(), null, note);
        } else {
            transactionService.recordLiabilityMovementAsSystem(order.getFamilyId(), liability.getId(),
                    LiabilityMovementKind.ORDER_ATTACH, amount, month, order.getId(), null, source, note);
        }
    }

    /** Mã đơn để hiển thị trong thông báo. */
    private static String label(Order order) {
        return order.getOrderId() != null ? order.getOrderId() : String.valueOf(order.getId());
    }

    /* ======================= Tiện ích ======================= */

    /** Khoản nợ phải tồn tại và thuộc gia đình đăng nhập (FR-012). */
    public Liability requireOwnLiability(UUID liabilityId) {
        Liability liability = liabilityRepo.findById(liabilityId)
                .orElseThrow(() -> new BusinessException("LIABILITY_NOT_FOUND", "Khoản nợ không tồn tại: " + liabilityId));
        if (!familyContext.getCurrentFamilyId().equals(liability.getFamilyId())) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Khoản nợ không thuộc gia đình hiện tại");
        }
        return liability;
    }
}
