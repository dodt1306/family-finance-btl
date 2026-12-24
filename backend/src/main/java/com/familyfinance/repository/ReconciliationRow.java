package com.familyfinance.repository;

import java.util.UUID;

/** Một dòng của view v_account_reconciliation. */
public interface ReconciliationRow {
    /** Mã tài khoản. */
    UUID getAccountId();

    /** Tên tài khoản. */
    String getAccountName();

    /** Số dư lưu trong bảng accounts. */
    Long getCachedBalance();

    /** Số dư tính từ sổ cái. */
    Long getLedgerBalance();

    /** Chênh lệch giữa hai số; đúng thì bằng 0. */
    Long getDiff();
}
