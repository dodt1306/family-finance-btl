package com.familyfinance.service;

import com.familyfinance.domain.enumtype.GmailReasonCode;
import lombok.Getter;

/** 009 research R9: lỗi khi AI đọc email, đã phân loại (AI_RATE_LIMITED / AI_UNAVAILABLE / EXTRACT_FAILED). */
@Getter
public class GeminiException extends RuntimeException {

    private final GmailReasonCode reason;

    /** Lỗi gọi Gemini kèm mã lý do và nguyên nhân gốc. */
    public GeminiException(GmailReasonCode reason, String detail, Throwable cause) {
        super(reason + (detail == null ? "" : ": " + detail), cause);
        this.reason = reason;
    }
}
