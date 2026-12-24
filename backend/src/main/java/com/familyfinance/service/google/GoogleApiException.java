package com.familyfinance.service.google;

import com.familyfinance.domain.enumtype.GmailReasonCode;
import lombok.Getter;

/**
 * 009 research R4: lỗi khi gọi Google, đã phân loại.
 * <ul>
 *   <li>{@link Kind#AUTH_REVOKED}: quyền bị thu hồi / hết hiệu lực → liên kết "Cần kết nối lại".</li>
 *   <li>{@link Kind#TEMPORARY}: mạng, giới hạn tần suất, Google lỗi → "Lỗi tạm thời", tự thử lại.</li>
 * </ul>
 */
@Getter
public class GoogleApiException extends RuntimeException {

    /** Loại lỗi: mất quyền (phải kết nối lại) hoặc tạm thời (thử lại được). */
    public enum Kind { AUTH_REVOKED, TEMPORARY }

    private final Kind kind;
    private final GmailReasonCode reasonCode;

    /** Lỗi Google kèm loại và mã lý do. */
    public GoogleApiException(Kind kind, GmailReasonCode reasonCode, String detail) {
        super(reasonCode + (detail == null ? "" : ": " + detail));
        this.kind = kind;
        this.reasonCode = reasonCode;
    }

    /** Lỗi có phải do mất quyền truy cập không. */
    public boolean isAuthRevoked() {
        return kind == Kind.AUTH_REVOKED;
    }
}
