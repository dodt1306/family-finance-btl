package com.familyfinance.domain.enumtype;

/** Cách tính lại lịch khi trả trước hạn (FR-013). */
public enum PrepayMode {
    /** Giữ gốc mỗi kỳ, số kỳ giảm (mặc định). */
    SHORTEN_TERM,
    /** Giữ ngày đến hạn cuối, gốc mỗi kỳ giảm. */
    REDUCE_INSTALLMENT
}
