package com.familyfinance.gmail;

import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.service.gmail.GoogleErrorClassifier;
import com.familyfinance.service.google.GoogleApiException;
import com.familyfinance.service.google.GoogleApiException.Kind;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/** 009 T036: bảng phân loại lỗi Google ở research R4. JUnit thuần. */
class GoogleErrorClassifierTest {

    private static void expect(GoogleApiException e, Kind kind, GmailReasonCode code) {
        assertThat(e.getKind()).isEqualTo(kind);
        assertThat(e.getReasonCode()).isEqualTo(code);
    }

    @Test
    void invalidGrantOnRefreshMeansRevoked() {
        expect(GoogleErrorClassifier.classify(400, "{\"error\":\"invalid_grant\"}", true, false),
                Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED);
    }

    @Test
    void unauthorizedRightAfterRefreshMeansRevoked_otherwiseTemporary() {
        expect(GoogleErrorClassifier.classify(401, "", false, true), Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED);
        expect(GoogleErrorClassifier.classify(401, "", false, false), Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE);
    }

    @Test
    void insufficientPermissionsMeansScopeMissing() {
        expect(GoogleErrorClassifier.classify(403, "{\"reason\":\"insufficientPermissions\"}", false, false),
                Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_SCOPE_MISSING);
    }

    @Test
    void rateLimitsAreTemporary() {
        expect(GoogleErrorClassifier.classify(429, "", false, false), Kind.TEMPORARY, GmailReasonCode.GOOGLE_RATE_LIMITED);
        expect(GoogleErrorClassifier.classify(403, "{\"reason\":\"userRateLimitExceeded\"}", false, false),
                Kind.TEMPORARY, GmailReasonCode.GOOGLE_RATE_LIMITED);
        expect(GoogleErrorClassifier.classify(403, "{\"reason\":\"rateLimitExceeded\"}", false, false),
                Kind.TEMPORARY, GmailReasonCode.GOOGLE_RATE_LIMITED);
    }

    @Test
    void serverAndNetworkErrorsAreTemporary() {
        expect(GoogleErrorClassifier.classify(503, "", false, false), Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE);
        expect(GoogleErrorClassifier.classify(500, "", true, false), Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE);
        expect(GoogleErrorClassifier.network(new SocketTimeoutException()), Kind.TEMPORARY, GmailReasonCode.NETWORK_ERROR);
    }
}
