package com.familyfinance.service.gmail;

import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.service.google.GoogleApiClient;
import com.familyfinance.service.google.GoogleApiClient.TokenResult;
import com.familyfinance.service.google.GoogleApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/** 009: access token còn hạn cho một liên kết; làm mới sớm 5 phút. */
@Service
@RequiredArgsConstructor
public class GmailTokenService {

    private static final Duration EARLY = Duration.ofMinutes(5);

    private final GoogleApiClient google;
    private final GmailAccountRepo gmailAccountRepo;
    private final TransactionTemplate tx;

    /** Token dùng được ngay. {@code refreshed} = vừa làm mới (để phân loại lỗi 401, research R4). */
    public record FreshToken(String accessToken, boolean refreshed) {
    }

    /** Token còn hạn thì dùng tiếp, sắp hết hạn thì xin token mới. */
    public FreshToken freshAccessToken(GmailAccount link) {
        boolean valid = link.getAccessToken() != null && link.getExpiry() != null
                && Instant.now().isBefore(link.getExpiry().minus(EARLY));
        if (valid) {
            return new FreshToken(link.getAccessToken(), false);
        }
        if (link.getRefreshToken() == null || link.getRefreshToken().isBlank()) {
            throw new GoogleApiException(GoogleApiException.Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_REFRESH_MISSING, null);
        }
        TokenResult t = google.refresh(link.getRefreshToken());
        Instant expiry = Instant.now().plusSeconds(t.expiresInSeconds());
        tx.executeWithoutResult(s -> gmailAccountRepo.findById(link.getId()).ifPresent(a -> {
            a.setAccessToken(t.accessToken());
            a.setExpiry(expiry);
            if (t.refreshToken() != null) {
                a.setRefreshToken(t.refreshToken());
            }
            gmailAccountRepo.save(a);
        }));
        link.setAccessToken(t.accessToken());
        link.setExpiry(expiry);
        return new FreshToken(t.accessToken(), true);
    }
}
