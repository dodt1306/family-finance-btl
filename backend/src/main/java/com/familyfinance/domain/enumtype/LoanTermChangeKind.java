package com.familyfinance.domain.enumtype;

/** Loại thay đổi điều khoản khoản vay theo thời gian (loan_term_changes.kind). */
public enum LoanTermChangeKind {
    /** Lãi suất %/năm. */
    RATE,
    /** Gốc mỗi kỳ (VND). */
    INSTALLMENT_PRINCIPAL
}
