package com.familyfinance.repository;

import com.familyfinance.domain.entity.FundMovement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 007: phân bổ quỹ. Ghi CHỈ qua record / reverseBatch, và CHỈ FundService được gọi
 * (SingleWritePathTest kiểm tra).
 */
public interface FundMovementRepo extends JpaRepository<FundMovement, UUID> {

    /** p_lines: JSON [{"from": uuid|null, "to": uuid|null, "amount": n}, ...]. */
    @Procedure(procedureName = "sp_record_fund_movements")
    void record(@Param("p_family_id") UUID familyId,
                @Param("p_account_id") UUID accountId,
                @Param("p_batch_id") UUID batchId,
                @Param("p_lines") String linesJson,
                @Param("p_date") LocalDate date,
                @Param("p_note") String note,
                @Param("p_actor") UUID actor,
                @Param("p_idem") String idempotencyKey);

    /** Hủy một lô phân bổ bằng các dòng đảo (sp_reverse_fund_batch). */
    @Procedure(procedureName = "sp_reverse_fund_batch")
    void reverseBatch(@Param("p_family_id") UUID familyId,
                      @Param("p_batch_id") UUID batchId,
                      @Param("p_new_batch_id") UUID newBatchId,
                      @Param("p_actor") UUID actor,
                      @Param("p_idem") String idempotencyKey);

    /** Lô đã ghi với khóa chống trùng (dòng đầu tiên mang khóa idem || ':1'). */
    Optional<FundMovement> findFirstByFamilyIdAndIdempotencyKey(UUID familyId, String idempotencyKey);

    /** Một dòng bất kỳ của lô, để biết lô thuộc tài khoản nào. */
    Optional<FundMovement> findFirstByBatchId(UUID batchId);

    /**
     * Lịch sử một quỹ: bút toán gắn quỹ trên tài khoản chứa + dòng phân bổ, số dư sau dòng tính trên
     * toàn bộ lịch sử. month rỗng = mọi tháng.
     * Cột: date, source, kind, note, amount, balance_after, transaction_id, batch_id, counter_fund,
     *      reversible.
     */
    @Query(value = """
            WITH h AS (
                SELECT le.date, le.created_at, 'LEDGER' AS source, le.kind, le.note, ll.amount,
                       le.transaction_id, CAST(NULL AS uuid) AS batch_id, CAST(NULL AS text) AS counter_fund,
                       false AS reversible, le.closing_month
                FROM ledger_entries le
                JOIN funds f ON f.id = le.fund_id
                JOIN ledger_lines ll ON ll.entry_id = le.id AND ll.account_id = f.account_id
                WHERE le.fund_id = :fund
                UNION ALL
                SELECT m.date, m.created_at, 'MOVEMENT',
                       CASE WHEN m.reverses_movement_id IS NULL THEN 'ORIGINAL' ELSE 'REVERSAL' END,
                       m.note,
                       CASE WHEN m.to_fund_id = :fund THEN m.amount ELSE -m.amount END,
                       CAST(NULL AS uuid), m.batch_id,
                       (SELECT name FROM funds WHERE id =
                            CASE WHEN m.to_fund_id = :fund THEN m.from_fund_id ELSE m.to_fund_id END),
                       (m.reverses_movement_id IS NULL
                        AND NOT EXISTS (SELECT 1 FROM fund_movements rv JOIN fund_movements x
                                          ON x.id = rv.reverses_movement_id WHERE x.batch_id = m.batch_id)
                        AND NOT fn_period_locked(m.family_id, m.closing_month)),
                       m.closing_month
                FROM fund_movements m
                WHERE m.to_fund_id = :fund OR m.from_fund_id = :fund
            ), b AS (
                SELECT h.*, sum(amount) OVER (ORDER BY date, created_at) AS balance_after FROM h
            )
            SELECT date, source, kind, note, amount, balance_after, transaction_id, batch_id, counter_fund,
                   reversible
            FROM b
            WHERE (:month = '' OR to_char(date, 'YYYY-MM') = :month)
            ORDER BY date DESC, created_at DESC
            LIMIT :size OFFSET :offset
            """, nativeQuery = true)
    List<Object[]> history(@Param("fund") UUID fundId, @Param("month") String month,
                           @Param("size") int size, @Param("offset") int offset);

    /** Tổng số dòng lịch sử của quỹ, để phân trang. */
    @Query(value = """
            SELECT count(*) FROM (
                SELECT le.date FROM ledger_entries le
                JOIN funds f ON f.id = le.fund_id
                JOIN ledger_lines ll ON ll.entry_id = le.id AND ll.account_id = f.account_id
                WHERE le.fund_id = :fund
                UNION ALL
                SELECT m.date FROM fund_movements m WHERE m.to_fund_id = :fund OR m.from_fund_id = :fund
            ) h
            WHERE (:month = '' OR to_char(date, 'YYYY-MM') = :month)
            """, nativeQuery = true)
    long historyCount(@Param("fund") UUID fundId, @Param("month") String month);
}
