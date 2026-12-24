package com.familyfinance.repository;

import com.familyfinance.domain.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng ledger_entries. */
public interface LedgerEntryRepo extends JpaRepository<LedgerEntry, UUID> {

    /** Các bút toán của một giao dịch theo thứ tự ghi. */
    List<LedgerEntry> findByTransactionIdAndFamilyIdOrderByCreatedAtAsc(UUID transactionId, UUID familyId);

    /** Bút toán trả nợ (gốc, đảo, thay thế, điều chỉnh) của một khoản nợ — lịch sử khoản nợ (003 FR-010). */
    List<LedgerEntry> findByLiabilityIdAndFamilyIdOrderByCreatedAtAsc(UUID liabilityId, UUID familyId);

    /** Yêu cầu có khóa này đã được ghi chưa. */
    boolean existsByFamilyIdAndIdempotencyKey(UUID familyId, String idempotencyKey);

    /** Bút toán đã ghi với khóa chống trùng. */
    Optional<LedgerEntry> findFirstByFamilyIdAndIdempotencyKey(UUID familyId, String idempotencyKey);

    /** Một dòng: carry_in, income, expense, allocation, withdrawal, adjustment_net, spendable. */
    @Query(value = "SELECT * FROM fn_month_summary(:familyId, :month)", nativeQuery = true)
    List<Object[]> monthSummary(@Param("familyId") UUID familyId, @Param("month") String month);

    /**
     * Tiền trả nợ có dấu theo (khoản nợ, tháng hạch toán), chỉ tháng {@code <= latestClosed}
     * (spec 006 R2). Cùng quy tắc với fn_liability_paid: entry đảo mang dấu âm, bỏ OPENING.
     * Mỗi dòng: liability_id, closing_month, paid.
     */
    @Query(value = """
            SELECT e.liability_id, e.closing_month,
                   coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)
            FROM ledger_entries e
            WHERE e.family_id = :familyId
              AND e.liability_id IS NOT NULL
              AND e.type IN ('EXPENSE', 'TRANSFER')
              AND e.kind <> 'OPENING'
              AND e.closing_month <= :latestClosed
            GROUP BY e.liability_id, e.closing_month
            """, nativeQuery = true)
    List<Object[]> closedPaymentsByMonth(@Param("familyId") UUID familyId,
                                         @Param("latestClosed") String latestClosed);

    /** Như {@link #closedPaymentsByMonth(UUID, String)} cho một khoản nợ. */
    @Query(value = """
            SELECT e.liability_id, e.closing_month,
                   coalesce(sum(CASE WHEN e.reverses_entry_id IS NOT NULL THEN -e.amount ELSE e.amount END), 0)
            FROM ledger_entries e
            WHERE e.family_id = :familyId
              AND e.liability_id = :liabilityId
              AND e.type IN ('EXPENSE', 'TRANSFER')
              AND e.kind <> 'OPENING'
              AND e.closing_month <= :latestClosed
            GROUP BY e.liability_id, e.closing_month
            """, nativeQuery = true)
    List<Object[]> closedPaymentsByMonth(@Param("familyId") UUID familyId,
                                         @Param("liabilityId") UUID liabilityId,
                                         @Param("latestClosed") String latestClosed);

    /** Đối soát số dư cache với tổng sổ cái cho từng tài khoản của gia đình (FR-021). */
    @Query(value = """
            SELECT account_id     AS "accountId",
                   account_name   AS "accountName",
                   cached_balance AS "cachedBalance",
                   ledger_balance AS "ledgerBalance",
                   diff           AS "diff"
            FROM v_account_reconciliation
            WHERE family_id = :familyId
            ORDER BY account_name
            """, nativeQuery = true)
    List<ReconciliationRow> reconciliation(@Param("familyId") UUID familyId);
}
