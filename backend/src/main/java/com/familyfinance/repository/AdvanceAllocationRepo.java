package com.familyfinance.repository;

import com.familyfinance.domain.entity.AdvanceAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * 011: phân bổ hoàn trả tạm ứng. Mọi truy vấn đọc là native (không qua cache cấp 1 của Hibernate) để bước
 * kiểm tra lúc ghi thấy được phân bổ người khác vừa commit (research R3).
 */
public interface AdvanceAllocationRepo extends JpaRepository<AdvanceAllocation, UUID> {

    /**
     * Ghi phân bổ chọn của một lần hoàn trả. CHỈ TransactionService được gọi (cửa ghi duy nhất);
     * SingleWritePathTest kiểm tra điều này.
     */
    @Procedure(procedureName = "sp_record_advance_allocations")
    void record(@Param("p_family_id") UUID familyId,
                @Param("p_advance_account_id") UUID advanceAccountId,
                @Param("p_repay_transaction_id") UUID repayTransactionId,
                @Param("p_lines") String linesJson,
                @Param("p_actor") UUID actor);

    /** Một khoản tạm ứng (tiền đi ra từ tài khoản ADVANCE). */
    interface ItemRow {
        String getItemType();

        UUID getItemId();

        /** YYYY-MM-DD (ép kiểu trong SQL để không phụ thuộc cách driver trả cột date). */
        String getDate();

        Long getAmount();

        String getNote();

        String getTxType();

        String getClosingMonth();

        Integer getVersion();

        UUID getCreatedBy();
    }

    /** Một lần tiền vào tài khoản ADVANCE (hoàn trả). */
    interface InflowRow {
        String getSourceType();

        UUID getSourceId();

        /** YYYY-MM-DD. */
        String getDate();

        Long getAmount();

        UUID getAccountFrom();

        String getNote();

        String getClosingMonth();

        UUID getCreatedBy();
    }

    /** Một phân bổ do người dùng chọn khi hoàn trả. */
    interface SelectedRow {
        UUID getRepayTransactionId();

        UUID getItemTransactionId();

        UUID getItemEntryId();

        /** Giao dịch hiệu lực cuối chuỗi điều chỉnh thay thế của item_transaction_id (research R4). */
        UUID getMappedItemTx();

        Long getAmount();
    }

    /** Các khoản tạm ứng của tài khoản. */
    @Query(value = """
            SELECT item_type AS "itemType", item_id AS "itemId", date::text AS "date",
                   amount AS "amount", note AS "note", tx_type AS "txType", closing_month AS "closingMonth",
                   version AS "version", created_by AS "createdBy"
            FROM fn_advance_items(:accountId)
            """, nativeQuery = true)
    List<ItemRow> items(@Param("accountId") UUID accountId);

    /** Các lần tiền vào của tài khoản tạm ứng. */
    @Query(value = """
            SELECT source_type AS "sourceType", source_id AS "sourceId", date::text AS "date",
                   amount AS "amount", account_from AS "accountFrom", note AS "note",
                   closing_month AS "closingMonth", created_by AS "createdBy"
            FROM fn_advance_inflows(:accountId)
            """, nativeQuery = true)
    List<InflowRow> inflows(@Param("accountId") UUID accountId);

    /** Phân bổ chọn đang hiệu lực (lần hoàn trả còn ACTIVE và vẫn đi vào tài khoản), theo thứ tự ghi. */
    @Query(value = """
            SELECT a.repay_transaction_id AS "repayTransactionId", a.item_transaction_id AS "itemTransactionId",
                   a.item_entry_id AS "itemEntryId",
                   CASE WHEN a.item_transaction_id IS NOT NULL THEN fn_advance_current_item(a.item_transaction_id) END
                       AS "mappedItemTx",
                   a.amount AS "amount"
            FROM advance_allocations a
            JOIN transactions r ON r.id = a.repay_transaction_id
                               AND r.status = 'ACTIVE' AND r.account_to = a.advance_account_id
            WHERE a.advance_account_id = :accountId
            ORDER BY a.created_at, a.line_no
            """, nativeQuery = true)
    List<SelectedRow> effectiveSelected(@Param("accountId") UUID accountId);

    /** Giao dịch này đã gắn phân bổ hoàn trả chưa. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM advance_allocations WHERE repay_transaction_id = :txId)",
            nativeQuery = true)
    boolean existsByRepayTransactionId(@Param("txId") UUID transactionId);

    /** Tài khoản tạm ứng của gia đình có giao dịch tiền vào (ACTIVE) trong tháng hạch toán. */
    @Query(value = """
            SELECT DISTINCT a.id FROM accounts a
            JOIN transactions t ON t.account_to = a.id AND t.status = 'ACTIVE' AND t.closing_month = :month
            WHERE a.family_id = :familyId AND a.type = 'ADVANCE'
            """, nativeQuery = true)
    List<UUID> advanceAccountsWithInflowInMonth(@Param("familyId") UUID familyId, @Param("month") String month);
}
