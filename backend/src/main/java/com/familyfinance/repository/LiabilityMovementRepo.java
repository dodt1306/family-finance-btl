package com.familyfinance.repository;

import com.familyfinance.domain.entity.LiabilityMovement;
import com.familyfinance.domain.enumtype.LiabilityMovementKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng liability_movements. */
public interface LiabilityMovementRepo extends JpaRepository<LiabilityMovement, UUID> {

    /** Biến động của khoản nợ theo thứ tự ghi. */
    List<LiabilityMovement> findByLiabilityIdOrderByCreatedAtAsc(UUID liabilityId);

    /** Lần gắn / gỡ gần nhất của một đơn hàng. */
    Optional<LiabilityMovement> findFirstByLiabilityIdAndOrderIdAndKindOrderByCreatedAtDesc(
            UUID liabilityId, Integer orderId, LiabilityMovementKind kind);

    /** Biến động đã bị đảo chưa. */
    boolean existsByReversesMovementId(UUID reversesMovementId);

    /**
     * Mua trả sau phát sinh trong tháng: các đơn gắn nợ có tháng phát sinh = tháng đó và chưa bị gỡ.
     * Một dòng: tổng tiền, số đơn. Chỉ để hiển thị — không tính vào thu/chi (chi tính khi trả nợ).
     */
    @Query(value = """
            SELECT coalesce(sum(a.amount), 0), count(*)
            FROM liability_movements a
            WHERE a.family_id = :familyId
              AND a.kind = 'ORDER_ATTACH'
              AND a.effective_month = :month
              AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id)
            """, nativeQuery = true)
    List<Object[]> creditPurchases(@Param("familyId") UUID familyId, @Param("month") String month);

    /**
     * Lần gắn đơn hiện hành (ORDER_ATTACH chưa bị đảo) của gia đình, theo thứ tự phân bổ (spec 006 R2).
     * Mỗi dòng: liability_id, order_id, amount, created_at, id.
     */
    @Query(value = """
            SELECT a.liability_id, a.order_id, a.amount, a.created_at, a.id
            FROM liability_movements a
            WHERE a.family_id = :familyId
              AND a.kind = 'ORDER_ATTACH'
              AND a.order_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id)
            ORDER BY a.liability_id, a.created_at, a.id
            """, nativeQuery = true)
    List<Object[]> activeOrderAttachments(@Param("familyId") UUID familyId);

    /** Như {@link #activeOrderAttachments(UUID)} cho một khoản nợ. */
    @Query(value = """
            SELECT a.liability_id, a.order_id, a.amount, a.created_at, a.id
            FROM liability_movements a
            WHERE a.family_id = :familyId
              AND a.liability_id = :liabilityId
              AND a.kind = 'ORDER_ATTACH'
              AND a.order_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM liability_movements d WHERE d.reverses_movement_id = a.id)
            ORDER BY a.created_at, a.id
            """, nativeQuery = true)
    List<Object[]> activeOrderAttachments(@Param("familyId") UUID familyId, @Param("liabilityId") UUID liabilityId);

    /**
     * Số gốc không đến từ đơn (INITIAL_PRINCIPAL, MIGRATION_ADJUST, …) theo khoản nợ: được trả trước
     * các đơn (spec 006 Edge Cases). Mỗi dòng: liability_id, sum.
     */
    @Query(value = """
            SELECT m.liability_id, coalesce(sum(m.amount), 0)
            FROM liability_movements m
            WHERE m.family_id = :familyId
              AND m.kind NOT IN ('ORDER_ATTACH', 'ORDER_DETACH')
            GROUP BY m.liability_id
            """, nativeQuery = true)
    List<Object[]> basePrincipalByLiability(@Param("familyId") UUID familyId);

    /** Như {@link #basePrincipalByLiability(UUID)} cho một khoản nợ. */
    @Query(value = """
            SELECT m.liability_id, coalesce(sum(m.amount), 0)
            FROM liability_movements m
            WHERE m.family_id = :familyId
              AND m.liability_id = :liabilityId
              AND m.kind NOT IN ('ORDER_ATTACH', 'ORDER_DETACH')
            GROUP BY m.liability_id
            """, nativeQuery = true)
    List<Object[]> basePrincipalByLiability(@Param("familyId") UUID familyId, @Param("liabilityId") UUID liabilityId);

    /**
     * Ghi biến động số gốc. CHỈ TransactionService được gọi (cửa ghi duy nhất, research R1);
     * SingleWritePathTest kiểm tra điều này.
     */
    @Procedure(procedureName = "sp_record_liability_movement")
    void record(@Param("p_family_id") UUID familyId,
                @Param("p_liability_id") UUID liabilityId,
                @Param("p_kind") String kind,
                @Param("p_amount") Long amount,
                @Param("p_effective_month") String effectiveMonth,
                @Param("p_order_id") Integer orderId,
                @Param("p_reverses_movement_id") UUID reversesMovementId,
                @Param("p_source") String source,
                @Param("p_note") String note,
                @Param("p_actor") UUID actor);
}
