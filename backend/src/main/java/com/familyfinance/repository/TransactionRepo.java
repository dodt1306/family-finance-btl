package com.familyfinance.repository;

import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.TransactionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng transactions. */
public interface TransactionRepo extends JpaRepository<Transaction, UUID> {

    /** Giao dịch hiện hành (chưa hủy) của tháng. */
    List<Transaction> findByFamilyIdAndClosingMonthAndStatus(UUID familyId, String closingMonth, TransactionStatus status);

    /** Giao dịch đang hiệu lực trong tháng. */
    default List<Transaction> findActiveByFamilyAndMonth(UUID familyId, String closingMonth) {
        return findByFamilyIdAndClosingMonthAndStatus(familyId, closingMonth, TransactionStatus.ACTIVE);
    }

    /** Mọi giao dịch của tháng, kể cả đã hủy — chỉ dùng khi người dùng muốn xem lại giao dịch đã hủy. */
    List<Transaction> findByFamilyIdAndClosingMonth(UUID familyId, String closingMonth);

    /** Giao dịch đi ra từ tài khoản theo trạng thái. */
    List<Transaction> findByAccountFromAndStatus(UUID accountFrom, TransactionStatus status);

    /** Giao dịch thay thế (sinh từ điều chỉnh) của một giao dịch gốc. */
    Optional<Transaction> findFirstByAdjustsTransactionIdAndFamilyIdAndStatus(UUID adjustsTransactionId, UUID familyId,
                                                                             TransactionStatus status);

    /**
     * Ghi giao dịch: chỉ chèn bút toán (ORIGINAL, hoặc REVERSAL + REPLACEMENT khi id đã tồn tại).
     * 14 tham số đầu giữ nguyên thứ tự cũ.
     */
    @Procedure(procedureName = "sp_save_transaction")
    void saveTransaction(
            @Param("p_id") UUID id,
            @Param("p_type") String type,
            @Param("p_amount") Long amount,
            @Param("p_account_from") UUID accountFrom,
            @Param("p_account_to") UUID accountTo,
            @Param("p_note") String note,
            @Param("p_date") LocalDate date,
            @Param("p_closing_month") String closingMonth,
            @Param("p_source") String source,
            @Param("p_family_id") UUID familyId,
            @Param("p_owner_type") String ownerType,
            @Param("p_fund_id") UUID fundId,
            @Param("p_liability_id") UUID liabilityId,
            @Param("p_recurring_item_id") UUID recurringItemId,
            @Param("p_actor") UUID actor,
            @Param("p_idempotency_key") String idempotencyKey,
            @Param("p_expected_version") Integer expectedVersion,
            @Param("p_adjusts_transaction_id") UUID adjustsTransactionId,
            @Param("p_reason") String reason
    );

    /** Hủy giao dịch = bút toán đảo + status VOIDED (không xóa dòng nào). */
    @Procedure(procedureName = "sp_delete_transaction")
    void deleteTransaction(
            @Param("p_id") UUID id,
            @Param("p_actor") UUID actor,
            @Param("p_expected_version") Integer expectedVersion,
            @Param("p_reason") String reason,
            @Param("p_family_id") UUID familyId
    );

    /**
     * 012: hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc: hủy giao dịch thay thế (nếu còn) và ghi lại
     * giao dịch gốc vào tháng của bút toán điều chỉnh; gốc trở lại ACTIVE.
     */
    @Procedure(procedureName = "sp_undo_adjustment")
    void undoAdjustment(
            @Param("p_id") UUID id,
            @Param("p_family_id") UUID familyId,
            @Param("p_actor") UUID actor,
            @Param("p_reason") String reason,
            @Param("p_idempotency_key") String idempotencyKey,
            @Param("p_expected_version") Integer expectedVersion
    );

    /** Một điều chỉnh đang hiệu lực: giao dịch gốc, bút toán điều chỉnh và giao dịch thay thế (nếu còn). */
    interface LiveAdjustmentRow {
        UUID getOriginalId();

        String getOriginalMonth();

        /** YYYY-MM-DD. */
        String getOriginalDate();

        String getType();

        Long getAmount();

        String getNote();

        Integer getOriginalVersion();

        String getAdjustmentMonth();

        String getReason();

        /** ISO-8601 (UTC). */
        String getAdjustedAt();

        UUID getAdjustedBy();

        UUID getReplacementId();

        Long getReplacementAmount();

        String getReplacementNote();

        String getReplacementMonth();

        /** YYYY-MM-DD. */
        String getReplacementDate();

        Boolean getUndoable();
    }

    /**
     * 012: điều chỉnh đang hiệu lực có bút toán điều chỉnh hoặc giao dịch thay thế thuộc tháng {@code month}.
     * undoable = mọi tháng liên quan (tháng ghi điều chỉnh, tháng của giao dịch thay thế) còn mở.
     */
    @Query(value = """
            SELECT o.id AS "originalId", o.closing_month AS "originalMonth", to_char(o.date, 'YYYY-MM-DD') AS "originalDate",
                   o.type AS "type", o.amount AS "amount", o.note AS "note", o.version AS "originalVersion",
                   a.closing_month AS "adjustmentMonth", a.reason AS "reason",
                   to_char(a.created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') AS "adjustedAt",
                   a.created_by AS "adjustedBy",
                   r.id AS "replacementId", r.amount AS "replacementAmount", r.note AS "replacementNote",
                   r.closing_month AS "replacementMonth", to_char(r.date, 'YYYY-MM-DD') AS "replacementDate",
                   (NOT fn_period_locked(o.family_id, a.closing_month)
                    AND (r.id IS NULL OR NOT fn_period_locked(o.family_id, r.closing_month))) AS "undoable"
            FROM ledger_entries a
            JOIN transactions o ON o.id = a.transaction_id AND o.status = 'VOIDED'
            LEFT JOIN transactions r ON r.adjusts_transaction_id = o.id AND r.status = 'ACTIVE'
            WHERE a.family_id = :familyId
              AND a.kind = 'ADJUSTMENT' AND a.reverses_entry_id IS NOT NULL
              AND a.id = fn_live_adjustment_entry(o.id)
              AND (a.closing_month = :month OR r.closing_month = :month)
            ORDER BY a.created_at
            """, nativeQuery = true)
    List<LiveAdjustmentRow> findLiveAdjustments(@Param("familyId") UUID familyId, @Param("month") String month);

    /* ===== 005: gợi ý cố định (chỉ đọc) ===== */

    /** Dòng (mục, tháng, giao dịch) của giao dịch ACTIVE có recurring_item_id thuộc tập mục. */
    interface RecurringTxRow {
        UUID getRecurringItemId();

        String getClosingMonth();

        UUID getId();
    }

    /** Giao dịch đang hiệu lực sinh từ các khoản định kỳ. */
    @Query(value = "SELECT recurring_item_id AS recurringItemId, closing_month AS closingMonth, id AS id "
            + "FROM transactions WHERE status = 'ACTIVE' AND recurring_item_id IN (:itemIds)", nativeQuery = true)
    List<RecurringTxRow> findActiveRecurringRows(@Param("itemIds") Collection<UUID> itemIds);

    /** Một mắt xích trong chuỗi điều chỉnh: giao dịch, còn ACTIVE không, và giao dịch nó thay thế. */
    interface TxChainRow {
        UUID getId();

        Boolean getActive();

        UUID getAdjustsTransactionId();
    }

    /** Các giao dịch xuất phát + mọi giao dịch thay thế (đệ quy theo adjusts_transaction_id). */
    @Query(value = "WITH RECURSIVE chain AS ("
            + " SELECT id, status, adjusts_transaction_id FROM transactions WHERE id IN (:ids)"
            + " UNION"
            + " SELECT t.id, t.status, t.adjusts_transaction_id FROM transactions t"
            + " JOIN chain c ON t.adjusts_transaction_id = c.id)"
            + " SELECT id AS id, (status = 'ACTIVE') AS active, adjusts_transaction_id AS adjustsTransactionId FROM chain",
            nativeQuery = true)
    List<TxChainRow> findAdjustmentChain(@Param("ids") Collection<UUID> ids);

    /** Khoản định kỳ đã từng sinh giao dịch chưa. */
    boolean existsByRecurringItemId(UUID recurringItemId);
}
