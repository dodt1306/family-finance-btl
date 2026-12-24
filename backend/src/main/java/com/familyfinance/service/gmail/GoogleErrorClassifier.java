package com.familyfinance.service.gmail;

import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.service.google.GoogleApiException;
import com.familyfinance.service.google.GoogleApiException.Kind;

/**
 * 009 research R4: phân loại lỗi Google thành "cần kết nối lại" hay "tạm thời". Lớp thuần, không phụ thuộc Spring.
 */
public final class GoogleErrorClassifier {

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private GoogleErrorClassifier() {
    }

    /**
     * @param httpStatus     mã HTTP (0 nếu không có phản hồi)
     * @param body           body lỗi (có thể null)
     * @param tokenEndpoint  true nếu lỗi đến từ oauth2.googleapis.com/token (làm mới token)
     * @param justRefreshed  true nếu access token vừa được làm mới ngay trước lời gọi này
     */
    public static GoogleApiException classify(int httpStatus, String body, boolean tokenEndpoint, boolean justRefreshed) {
        String b = body == null ? "" : body;
        if (tokenEndpoint && b.contains("invalid_grant")) {
            return new GoogleApiException(Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED, "invalid_grant");
        }
        if (httpStatus == 401) {
            return justRefreshed
                    ? new GoogleApiException(Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED, "401 sau khi làm mới token")
                    : new GoogleApiException(Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE, "401");
        }
        if (httpStatus == 429 || b.contains("rateLimitExceeded") || b.contains("userRateLimitExceeded")) {
            return new GoogleApiException(Kind.TEMPORARY, GmailReasonCode.GOOGLE_RATE_LIMITED, "HTTP " + httpStatus);
        }
        if (httpStatus == 403 && (b.contains("insufficientPermissions") || b.contains("ACCESS_TOKEN_SCOPE_INSUFFICIENT"))) {
            return new GoogleApiException(Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_SCOPE_MISSING, "insufficientPermissions");
        }
        if (httpStatus == 0) {
            return new GoogleApiException(Kind.TEMPORARY, GmailReasonCode.NETWORK_ERROR, "không có phản hồi");
        }
        return new GoogleApiException(Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE, "HTTP " + httpStatus);
    }

    /** Lỗi mạng (timeout, không kết nối được). */
    public static GoogleApiException network(Throwable cause) {
        return new GoogleApiException(Kind.TEMPORARY, GmailReasonCode.NETWORK_ERROR,
                cause == null ? null : cause.getClass().getSimpleName());
    }
}
