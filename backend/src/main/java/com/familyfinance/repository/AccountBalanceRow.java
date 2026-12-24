package com.familyfinance.repository;

import java.util.UUID;

/** Một dòng số dư tài khoản theo tháng (fn_month_account_balances hoặc monthly_closing_balances). */
public interface AccountBalanceRow {
    /** Mã tài khoản. */
    UUID getAccountId();

    /** Tên tài khoản. */
    String getAccountName();

    /** Loại tài khoản. */
    String getAccountType();

    /** Số dư đầu tháng. */
    Long getOpeningBalance();

    /** Tổng tiền vào trong tháng. */
    Long getTotalIncrease();

    /** Tổng tiền ra trong tháng. */
    Long getTotalDecrease();

    /** Số dư cuối tháng. */
    Long getClosingBalance();
}
