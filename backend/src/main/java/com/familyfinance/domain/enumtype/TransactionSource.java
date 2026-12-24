package com.familyfinance.domain.enumtype;

/** Nguồn gốc giao dịch: nhập tay, từ khoản định kỳ, chuyển đổi dữ liệu cũ, điều chỉnh. */
public enum TransactionSource {
    MANUAL,
    RECURRING,
    MIGRATION,
    ADJUSTMENT
}
