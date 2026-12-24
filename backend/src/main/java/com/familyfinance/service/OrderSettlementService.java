package com.familyfinance.service;

import com.familyfinance.dto.OrderSettlement;
import com.familyfinance.repository.AccountingPeriodRepo;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.repository.LiabilityMovementRepo;
import com.familyfinance.service.order.OrderSettlementCalculator;
import com.familyfinance.service.order.OrderSettlementCalculator.Attachment;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Trạng thái "đã thanh toán – khóa" của đơn đang gắn khoản nợ (spec 006 FR-001, FR-005, FR-006).
 * Chỉ đọc: tính từ biến động khoản nợ, bút toán trả nợ và tháng chốt muộn nhất (research R1–R3),
 * nên tự đúng khi mở lại / chốt lại tháng hoặc khi khoản trả bị đảo.
 */
@Service
@RequiredArgsConstructor
public class OrderSettlementService {

    private final LiabilityMovementRepo movementRepo;
    private final LedgerEntryRepo ledgerEntryRepo;
    private final AccountingPeriodRepo periodRepo;

    /** Mọi đơn đang gắn khoản nợ của gia đình, theo orderId. Đơn chưa gắn không có trong map. */
    @Transactional(readOnly = true)
    public Map<Integer, OrderSettlement> forFamily(UUID familyId) {
        String latestClosed = periodRepo.latestClosedMonth(familyId);
        return compute(
                movementRepo.activeOrderAttachments(familyId),
                movementRepo.basePrincipalByLiability(familyId),
                latestClosed == null ? List.of() : ledgerEntryRepo.closedPaymentsByMonth(familyId, latestClosed));
    }

    /** Các đơn đang gắn một khoản nợ, theo orderId. */
    @Transactional(readOnly = true)
    public Map<Integer, OrderSettlement> forLiability(UUID familyId, UUID liabilityId) {
        String latestClosed = periodRepo.latestClosedMonth(familyId);
        return compute(
                movementRepo.activeOrderAttachments(familyId, liabilityId),
                movementRepo.basePrincipalByLiability(familyId, liabilityId),
                latestClosed == null ? List.of()
                        : ledgerEntryRepo.closedPaymentsByMonth(familyId, liabilityId, latestClosed));
    }

    /** Chia số tiền đã trả của khoản nợ cho các đơn theo thứ tự gắn. */
    private Map<Integer, OrderSettlement> compute(List<Object[]> attachRows, List<Object[]> baseRows,
                                                  List<Object[]> paidRows) {
        // Hàng đợi theo khoản nợ; truy vấn đã sắp (created_at, id).
        Map<UUID, List<Attachment>> queues = new LinkedHashMap<>();
        for (Object[] r : attachRows) {
            UUID liabilityId = (UUID) r[0];
            queues.computeIfAbsent(liabilityId, k -> new ArrayList<>()).add(new Attachment(
                    ((Number) r[1]).intValue(), (UUID) r[4], ((Number) r[2]).longValue(), toOffset(r[3])));
        }
        Map<UUID, Long> base = new HashMap<>();
        for (Object[] r : baseRows) {
            base.put((UUID) r[0], ((Number) r[1]).longValue());
        }
        Map<UUID, TreeMap<String, Long>> paid = new HashMap<>();
        for (Object[] r : paidRows) {
            paid.computeIfAbsent((UUID) r[0], k -> new TreeMap<>())
                    .merge((String) r[1], ((Number) r[2]).longValue(), Long::sum);
        }

        Map<Integer, OrderSettlement> result = new HashMap<>();
        queues.forEach((liabilityId, queue) -> {
            for (OrderSettlement s : OrderSettlementCalculator.allocate(liabilityId,
                    base.getOrDefault(liabilityId, 0L), queue,
                    paid.getOrDefault(liabilityId, new TreeMap<>()))) {
                result.put(s.orderId(), s);
            }
        });
        return result;
    }

    /** Native query trả timestamptz dưới nhiều kiểu tùy phiên bản Hibernate / driver. */
    private static OffsetDateTime toOffset(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof OffsetDateTime o) {
            return o;
        }
        if (v instanceof Instant i) {
            return i.atOffset(ZoneOffset.UTC);
        }
        if (v instanceof Timestamp t) {
            return t.toInstant().atOffset(ZoneOffset.UTC);
        }
        if (v instanceof LocalDateTime l) {
            return l.atOffset(ZoneOffset.UTC);
        }
        throw new IllegalStateException("Kiểu thời gian không hỗ trợ: " + v.getClass());
    }
}
