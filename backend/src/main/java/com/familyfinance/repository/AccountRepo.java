package com.familyfinance.repository;

import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.enumtype.AccountType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng accounts. */
public interface AccountRepo extends JpaRepository<Account, UUID> {
    /** Tài khoản theo loại trong gia đình. */
    Optional<Account> findByFamilyIdAndType(UUID familyId, AccountType type);
    /** Tài khoản của gia đình khi chỉ có một. */
    Optional<Account> findByFamilyId(UUID familyId);

    /** Mọi tài khoản của gia đình, gồm cả đã đóng. */
    List<Account> findAllByFamilyId(UUID familyId);

    /** 007: tài khoản đang mở của gia đình (ô chọn, GET /api/accounts mặc định). */
    List<Account> findAllByFamilyIdAndClosedAtIsNull(UUID familyId);

    /** Tài khoản theo mã, chỉ khi thuộc gia đình. */
    Optional<Account> findByIdAndFamilyId(UUID id, UUID familyId);

    /** Số dư theo sổ cái (nguồn sự thật): mỗi dòng = account_id, tổng ledger_lines. */
    @Query(value = """
            SELECT l.account_id, coalesce(sum(l.amount), 0)
            FROM ledger_lines l
            WHERE l.account_id IN (:ids)
            GROUP BY l.account_id
            """, nativeQuery = true)
    List<Object[]> ledgerBalances(@Param("ids") Collection<UUID> ids);

    /** Số dư một tài khoản tính từ sổ cái. */
    @Query(value = "SELECT fn_ledger_balance(:id)", nativeQuery = true)
    long ledgerBalance(@Param("id") UUID accountId);

    /**
     * 007: tạo tài khoản + bút toán OPENING cho số dư ban đầu (sp_create_account). CHỈ AccountService
     * được gọi; SingleWritePathTest kiểm tra điều này.
     */
    @Procedure(procedureName = "sp_create_account")
    void createAccount(@Param("p_id") UUID id,
                       @Param("p_family_id") UUID familyId,
                       @Param("p_name") String name,
                       @Param("p_type") String type,
                       @Param("p_note") String note,
                       @Param("p_opening") Long opening,
                       @Param("p_opening_date") LocalDate openingDate,
                       @Param("p_actor") UUID actor,
                       @Param("p_idem") String idempotencyKey);

    /** Tên trùng (không phân biệt hoa thường) với một tài khoản đang mở khác của gia đình. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM accounts WHERE family_id = :familyId AND closed_at IS NULL
                           AND lower(name) = lower(btrim(:name)) AND id <> :excludeId)
            """, nativeQuery = true)
    boolean openNameTaken(@Param("familyId") UUID familyId, @Param("name") String name,
                          @Param("excludeId") UUID excludeId);

    /** Vào / ra trong tháng theo tài khoản (không tính bút toán OPENING): account_id, in, out. */
    @Query(value = """
            SELECT ll.account_id,
                   coalesce(sum(CASE WHEN ll.amount > 0 THEN ll.amount ELSE 0 END), 0),
                   coalesce(sum(CASE WHEN ll.amount < 0 THEN -ll.amount ELSE 0 END), 0)
            FROM ledger_lines ll
            JOIN ledger_entries le ON le.id = ll.entry_id
            WHERE ll.family_id = :familyId AND ll.closing_month = :month AND le.kind <> 'OPENING'
            GROUP BY ll.account_id
            """, nativeQuery = true)
    List<Object[]> monthFlows(@Param("familyId") UUID familyId, @Param("month") String month);

    /** Tài khoản đã có phát sinh trong sổ cái chưa. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM ledger_lines WHERE account_id = :id)", nativeQuery = true)
    boolean hasLedgerLines(@Param("id") UUID accountId);

    /** Số quỹ đang mở theo tài khoản chứa: account_id, count. */
    @Query(value = """
            SELECT account_id, count(*) FROM funds
            WHERE family_id = :familyId AND closed_at IS NULL
            GROUP BY account_id
            """, nativeQuery = true)
    List<Object[]> openFundCounts(@Param("familyId") UUID familyId);

    /** Tên các quỹ đang mở trong tài khoản. */
    @Query(value = "SELECT name FROM funds WHERE account_id = :id AND closed_at IS NULL ORDER BY name",
            nativeQuery = true)
    List<String> openFundNames(@Param("id") UUID accountId);

    /** Tài khoản có quỹ nào không, kể cả đã đóng. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM funds WHERE account_id = :id)", nativeQuery = true)
    boolean hasAnyFund(@Param("id") UUID accountId);

    /** Khoản cố định chưa lưu trữ đang dùng tài khoản làm tài khoản mặc định. */
    @Query(value = """
            SELECT name FROM recurring_items
            WHERE archived_at IS NULL AND (account_from = :id OR account_to = :id)
            ORDER BY name
            """, nativeQuery = true)
    List<String> activeRecurringNames(@Param("id") UUID accountId);

    /** Có khoản cố định (kể cả đã lưu trữ) hoặc giao dịch nào trỏ tới tài khoản không. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM recurring_items WHERE account_from = :id OR account_to = :id)
                OR EXISTS (SELECT 1 FROM transactions WHERE account_from = :id OR account_to = :id)
            """, nativeQuery = true)
    boolean isReferenced(@Param("id") UUID accountId);

    /**
     * Lịch sử sổ cái của tài khoản (mới nhất trước). balance_after tính trên TOÀN BỘ lịch sử rồi mới lọc
     * khoảng ngày / tháng hạch toán (month rỗng = mọi tháng) và phân trang (research R8).
     * Cột: line_id, entry_id, transaction_id, date, kind, type, note, fund_id, fund_name, amount,
     *      balance_after, counter_name.
     */
    @Query(value = """
            WITH l AS (
                SELECT ll.id AS line_id, le.id AS entry_id, le.transaction_id, le.date, le.created_at, ll.closing_month,
                       le.kind, le.type, le.note, le.fund_id, f.name AS fund_name, ll.amount,
                       sum(ll.amount) OVER (ORDER BY le.date, le.created_at, ll.id) AS balance_after,
                       (SELECT a.name FROM ledger_lines o JOIN accounts a ON a.id = o.account_id
                        WHERE o.entry_id = le.id AND o.account_id <> ll.account_id LIMIT 1) AS counter_name,
                       t.version AS tx_version, t.status AS tx_status, t.type AS tx_type, t.amount AS tx_amount,
                       t.date AS tx_date, t.closing_month AS tx_month, t.account_from, t.account_to, t.fund_id AS tx_fund,
                       t.liability_id, t.owner_type, t.note AS tx_note,
                       (le.kind IN ('ORIGINAL', 'REPLACEMENT', 'ADJUSTMENT') AND le.reverses_entry_id IS NULL
                        AND t.status = 'ACTIVE'
                        AND NOT EXISTS (SELECT 1 FROM ledger_entries rv WHERE rv.reverses_entry_id = le.id)) AS effective,
                       (t.id IS NOT NULL AND fn_period_locked(t.family_id, t.closing_month)) AS tx_locked,
                       EXISTS (SELECT 1 FROM loan_payments lp WHERE lp.transaction_id = t.id) AS in_loan_group
                FROM ledger_lines ll
                JOIN ledger_entries le ON le.id = ll.entry_id
                LEFT JOIN funds f ON f.id = le.fund_id
                LEFT JOIN transactions t ON t.id = le.transaction_id
                WHERE ll.account_id = :id
            )
            SELECT line_id, entry_id, transaction_id, date, kind, type, note, fund_id, fund_name, amount,
                   balance_after, counter_name, tx_version, tx_status, tx_type, tx_amount, tx_date, tx_month,
                   account_from, account_to, tx_fund, liability_id, owner_type, tx_note, effective, tx_locked,
                   in_loan_group
            FROM l
            WHERE date BETWEEN :from AND :to AND (:month = '' OR closing_month = :month)
            ORDER BY date DESC, created_at DESC, line_id DESC
            LIMIT :size OFFSET :offset
            """, nativeQuery = true)
    List<Object[]> ledgerPage(@Param("id") UUID accountId, @Param("month") String month, @Param("from") LocalDate from,
                              @Param("to") LocalDate to, @Param("size") int size, @Param("offset") int offset);

    /** count, tổng vào, tổng ra của khoảng ngày. */
    @Query(value = """
            SELECT count(*),
                   coalesce(sum(CASE WHEN ll.amount > 0 THEN ll.amount ELSE 0 END), 0),
                   coalesce(sum(CASE WHEN ll.amount < 0 THEN -ll.amount ELSE 0 END), 0)
            FROM ledger_lines ll
            JOIN ledger_entries le ON le.id = ll.entry_id
            WHERE ll.account_id = :id AND le.date BETWEEN :from AND :to
              AND (:month = '' OR ll.closing_month = :month)
            """, nativeQuery = true)
    List<Object[]> ledgerTotals(@Param("id") UUID accountId, @Param("month") String month, @Param("from") LocalDate from,
                                @Param("to") LocalDate to);
}
