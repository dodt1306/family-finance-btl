package com.familyfinance.domain.enumtype;

/** 009 contracts/api.md §C: kết quả liên kết, gửi về giao diện qua tham số gmailResult. */
public enum OAuthResult {
    CONNECTED, RECONNECTED, CANCELLED, MISSING_SCOPE, OWNED_BY_OTHER_FAMILY, EMAIL_MISMATCH,
    INVALID_STATE, NOT_CONFIGURED, ERROR
}
