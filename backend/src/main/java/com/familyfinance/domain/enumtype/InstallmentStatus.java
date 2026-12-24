package com.familyfinance.domain.enumtype;

/** Trạng thái một kỳ trả nợ (tính ra, không lưu; research R5). */
public enum InstallmentStatus {
    PAID_BEFORE_TRACKING, UPCOMING, DUE, OVERDUE, PAID, PAID_LATE, PARTIAL
}
