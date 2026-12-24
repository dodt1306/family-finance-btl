package com.familyfinance.domain.enumtype;

/** 009 data-model §5: kết quả xử lý một email trong một lượt. DEFERRED = hoãn vì dịch vụ đọc email quá tải. */
public enum GmailRunItemOutcome {
    ORDER_CREATED, DUPLICATE, FAILED, DEFERRED
}
