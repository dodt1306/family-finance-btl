package com.familyfinance.repository;

import com.familyfinance.domain.entity.Account;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Truy vấn chỉ đọc cho dashboard (008). Gọi các hàm SQL của backend/sql/008_dashboard.sql;
 * không ghi gì (Nguyên tắc III).
 */
public interface AnalyticsRepo extends Repository<Account, UUID> {

    /** month, tx_date, bucket, amount, owner_type, fund_id, recurring_item_id, account_from, account_to. */
    @Query(value = """
            SELECT month, tx_date, bucket, amount, owner_type, fund_id, recurring_item_id, account_from, account_to
            FROM fn_month_flow_items(:familyId, :from, :to)
            """, nativeQuery = true)
    List<Object[]> flowItems(@Param("familyId") UUID familyId, @Param("from") String from, @Param("to") String to);

    /**
     * Một dòng mỗi tháng: month, income, expense_fixed, expense_manual, debt_payment, advance_repay, expense,
     * allocation_fund, allocation_savings, allocation, withdrawal, net_allocation, remaining, credit_purchases,
     * remaining_after_credit, loan_interest.
     */
    @Query(value = """
            SELECT month, income, expense_fixed, expense_manual, debt_payment, advance_repay, expense,
                   allocation_fund, allocation_savings, allocation, withdrawal, net_allocation, remaining,
                   credit_purchases, remaining_after_credit, loan_interest
            FROM fn_month_flow(:familyId, :from, :to)
            """, nativeQuery = true)
    List<Object[]> monthFlow(@Param("familyId") UUID familyId, @Param("from") String from, @Param("to") String to);

    /** month, account_id, account_type, balance. */
    @Query(value = "SELECT month, account_id, account_type, balance FROM fn_account_balance_series(:familyId, :from, :to, :until)",
            nativeQuery = true)
    List<Object[]> accountBalanceSeries(@Param("familyId") UUID familyId, @Param("from") String from,
                                        @Param("to") String to, @Param("until") String until);

    /** month, fund_id (NULL = chưa phân bổ), account_id, fund_type, balance. */
    @Query(value = "SELECT month, fund_id, account_id, fund_type, balance FROM fn_fund_balance_series(:familyId, :from, :to, :until)",
            nativeQuery = true)
    List<Object[]> fundBalanceSeries(@Param("familyId") UUID familyId, @Param("from") String from,
                                     @Param("to") String to, @Param("until") String until);

    /** month, liability_id, creditor_type, remaining, paid. */
    @Query(value = "SELECT month, liability_id, creditor_type, remaining, paid FROM fn_liability_balance_series(:familyId, :from, :to, :until)",
            nativeQuery = true)
    List<Object[]> liabilityBalanceSeries(@Param("familyId") UUID familyId, @Param("from") String from,
                                          @Param("to") String to, @Param("until") String until);

    /** Vào / ra theo tài khoản và tháng (không tính OPENING), cùng quy tắc với trang Tài khoản: month, account_id, type, in, out. */
    @Query(value = """
            SELECT ll.closing_month, ll.account_id, a.type,
                   coalesce(sum(CASE WHEN ll.amount > 0 THEN ll.amount ELSE 0 END), 0),
                   coalesce(sum(CASE WHEN ll.amount < 0 THEN -ll.amount ELSE 0 END), 0)
            FROM ledger_lines ll
            JOIN ledger_entries le ON le.id = ll.entry_id
            JOIN accounts a ON a.id = ll.account_id
            WHERE ll.family_id = :familyId AND ll.closing_month BETWEEN :from AND :to AND le.kind <> 'OPENING'
            GROUP BY ll.closing_month, ll.account_id, a.type
            """, nativeQuery = true)
    List<Object[]> accountFlows(@Param("familyId") UUID familyId, @Param("from") String from, @Param("to") String to);

    /** Các tháng đã chốt (bản chốt ACTIVE theo mô hình mới) trong khoảng. */
    @Query(value = """
            SELECT DISTINCT mc.month FROM monthly_closing mc
            WHERE mc.family_id = :familyId AND mc.status = 'ACTIVE' AND mc.closed_at IS NOT NULL
              AND mc.month BETWEEN :from AND :to
            ORDER BY mc.month
            """, nativeQuery = true)
    List<String> closedMonths(@Param("familyId") UUID familyId, @Param("from") String from, @Param("to") String to);

    /** id, name, type, closed (bool). */
    @Query(value = "SELECT id, name, type, (closed_at IS NOT NULL) FROM accounts WHERE family_id = :familyId",
            nativeQuery = true)
    List<Object[]> accounts(@Param("familyId") UUID familyId);

    /** id, name, type, account_id, closed (bool). */
    @Query(value = "SELECT id, name, type, account_id, (closed_at IS NOT NULL) FROM funds WHERE family_id = :familyId",
            nativeQuery = true)
    List<Object[]> funds(@Param("familyId") UUID familyId);

    /** id, name, creditor_type. */
    @Query(value = "SELECT id, name, creditor_type FROM liabilities WHERE family_id = :familyId", nativeQuery = true)
    List<Object[]> liabilities(@Param("familyId") UUID familyId);

    /** id, name. */
    @Query(value = "SELECT id, name FROM recurring_items WHERE family_id = :familyId", nativeQuery = true)
    List<Object[]> recurringItems(@Param("familyId") UUID familyId);
}
