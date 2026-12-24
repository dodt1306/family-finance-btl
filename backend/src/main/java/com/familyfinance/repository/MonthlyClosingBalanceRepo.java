package com.familyfinance.repository;

import com.familyfinance.domain.entity.MonthlyClosingBalance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Truy vấn bảng monthly_closing_balances. */
public interface MonthlyClosingBalanceRepo extends JpaRepository<MonthlyClosingBalance, MonthlyClosingBalance.Key> {

    /** Số dư từng tài khoản trong một bản chốt, kèm tên và loại tài khoản. */
    @Query(value = """
            SELECT b.account_id      AS "accountId",
                   a.name            AS "accountName",
                   a.type            AS "accountType",
                   b.opening_balance AS "openingBalance",
                   b.total_increase  AS "totalIncrease",
                   b.total_decrease  AS "totalDecrease",
                   b.closing_balance AS "closingBalance"
            FROM monthly_closing_balances b
            JOIN accounts a ON a.id = b.account_id
            WHERE b.closing_id = :closingId
            ORDER BY a.name
            """, nativeQuery = true)
    List<AccountBalanceRow> findRowsByClosingId(@Param("closingId") UUID closingId);
}
