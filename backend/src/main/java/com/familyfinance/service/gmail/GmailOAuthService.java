package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.config.GoogleOAuthProperties;
import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.entity.GmailOAuthState;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.domain.enumtype.OAuthPurpose;
import com.familyfinance.domain.enumtype.OAuthResult;
import com.familyfinance.dto.gmail.OAuthStartRequest;
import com.familyfinance.dto.gmail.OAuthStartResponse;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailMessageRepo;
import com.familyfinance.repository.GmailOAuthStateRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.google.GoogleApiClient;
import com.familyfinance.service.google.GoogleApiClient.TokenResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * 009 US1 (FR-005, FR-008–FR-010, FR-014): liên kết / kết nối lại Gmail qua Google.
 * Gia đình của liên kết <b>chỉ</b> lấy từ phiên {@code gmail_oauth_states} do người dùng đăng nhập tạo (research R1).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GmailOAuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final GoogleOAuthProperties oauthProps;
    private final GmailSyncProperties syncProps;
    private final ReturnOriginPolicy originPolicy;
    private final GoogleApiClient google;
    private final GmailOAuthStateRepo stateRepo;
    private final GmailAccountRepo gmailAccountRepo;
    private final GmailMessageRepo messageRepo;
    private final GmailSyncService syncService;
    private final FamilyContext familyContext;
    private final TransactionTemplate tx;

    /* ============================== Bắt đầu ============================== */

    /** Tạo state và PKCE rồi trả về địa chỉ trang đồng ý của Google. */
    public OAuthStartResponse start(OAuthStartRequest req) {
        if (!oauthProps.isConfigured()) {
            throw new BusinessException("GMAIL_NOT_CONFIGURED", "Máy chủ chưa cấu hình kết nối Google");
        }
        String returnOrigin = originPolicy.requireAllowed(req.getReturnOrigin());
        UUID familyId = familyContext.getCurrentFamilyId();
        String loginHint = null;
        if (req.getPurpose() == OAuthPurpose.RECONNECT) {
            GmailAccount link = gmailAccountRepo.findByIdAndFamilyId(req.getLinkId(), familyId)
                    .orElseThrow(() -> new BusinessException("GMAIL_LINK_NOT_FOUND", "Không tìm thấy liên kết Gmail"));
            loginHint = link.getEmail();
        }
        stateRepo.deleteExpired();

        String state = randomToken();
        String verifier = randomToken();
        stateRepo.save(GmailOAuthState.builder()
                .state(state)
                .familyId(familyId)
                .userId(familyContext.getCurrentUserId())
                .purpose(req.getPurpose())
                .linkId(req.getPurpose() == OAuthPurpose.RECONNECT ? req.getLinkId() : null)
                .codeVerifier(verifier)
                .returnOrigin(returnOrigin)
                .expiresAt(Instant.now().plusSeconds(syncProps.getStateTtlMinutes() * 60L))
                .build());
        return new OAuthStartResponse(google.buildAuthUrl(state, challenge(verifier), loginHint));
    }

    /* ============================== Quay về ============================== */

    /** Xử lý lượt quay về từ Google; luôn trả URL chuyển hướng về trang Cài đặt (contracts/api.md §C). */
    public String handleCallback(String state, String code, String error) {
        if (!oauthProps.isConfigured()) {
            return redirect(originPolicy.fallback(), OAuthResult.NOT_CONFIGURED, null);
        }
        GmailOAuthState s = consume(state).orElse(null);
        if (s == null) {
            return redirect(originPolicy.fallback(), OAuthResult.INVALID_STATE, null);
        }
        try {
            Outcome o = complete(s, code, error);
            return redirect(s.getReturnOrigin(), o.result(), o.linkId());
        } catch (RuntimeException e) {
            log.error("Gmail: liên kết thất bại cho gia đình {}", s.getFamilyId(), e);
            return redirect(s.getReturnOrigin(), OAuthResult.ERROR, null);
        }
    }

    /** Kết quả liên kết và mã liên kết. */
    private record Outcome(OAuthResult result, Long linkId) {
    }

    /** Đổi code lấy token và lưu liên kết. */
    private Outcome complete(GmailOAuthState s, String code, String error) {
        if (error != null) {
            return new Outcome("access_denied".equals(error) ? OAuthResult.CANCELLED : OAuthResult.ERROR, null);
        }
        if (code == null || code.isBlank()) {
            return new Outcome(OAuthResult.ERROR, null);
        }
        TokenResult token = google.exchangeCode(code, s.getCodeVerifier());
        if (!hasReadonlyScope(token.scope())) {
            google.revoke(token.accessToken());
            return new Outcome(OAuthResult.MISSING_SCOPE, null);
        }
        String profile = google.getProfileEmail(token.accessToken(), true);
        if (profile == null || profile.isBlank()) {
            google.revoke(token.accessToken());
            return new Outcome(OAuthResult.ERROR, null);
        }
        String email = profile.trim().toLowerCase(java.util.Locale.ROOT);

        GmailAccount target;
        OAuthResult result;
        if (s.getPurpose() == OAuthPurpose.RECONNECT) {
            target = gmailAccountRepo.findByIdAndFamilyId(s.getLinkId(), s.getFamilyId()).orElse(null);
            if (target == null) {
                google.revoke(token.accessToken());
                return new Outcome(OAuthResult.ERROR, null);
            }
            if (target.getEmail() != null && !target.getEmail().equalsIgnoreCase(email)) {
                google.revoke(token.accessToken());
                return new Outcome(OAuthResult.EMAIL_MISMATCH, null);
            }
            result = OAuthResult.RECONNECTED;
        } else {
            Optional<GmailAccount> existing = gmailAccountRepo.findByEmailIgnoreCase(email);
            if (existing.isPresent() && !existing.get().getFamilyId().equals(s.getFamilyId())) {
                google.revoke(token.accessToken());
                return new Outcome(OAuthResult.OWNED_BY_OTHER_FAMILY, null);
            }
            target = existing.orElse(null);
            result = target != null && target.getStatus() == GmailLinkStatus.NEEDS_RECONNECT
                    ? OAuthResult.RECONNECTED : OAuthResult.CONNECTED;
        }
        boolean isNew = target == null;
        if (isNew && token.refreshToken() == null) {
            // Không có refresh token thì không đồng bộ được lâu dài.
            google.revoke(token.accessToken());
            return new Outcome(OAuthResult.ERROR, null);
        }

        GmailAccount saved;
        try {
            GmailAccount base = target;
            saved = tx.execute(st -> save(base, s, email, token));
        } catch (DataIntegrityViolationException e) {
            google.revoke(token.accessToken());
            return new Outcome(OAuthResult.OWNED_BY_OTHER_FAMILY, null);
        }
        syncService.submit(saved.getId(),
                saved.getLastSuccessAt() == null ? GmailSyncTrigger.INITIAL : GmailSyncTrigger.AUTO, s.getUserId());
        return new Outcome(result, saved.getId());
    }

    /** Tạo mới hoặc cập nhật liên kết; giữ nhãn, cờ tạm dừng, lịch sử (FR-009). */
    private GmailAccount save(GmailAccount existing, GmailOAuthState s, String email, TokenResult token) {
        Instant now = Instant.now();
        GmailAccount a = existing == null ? new GmailAccount()
                : gmailAccountRepo.findById(existing.getId()).orElseGet(GmailAccount::new);
        boolean isNew = a.getId() == null;
        if (isNew) {
            a.setFamilyId(s.getFamilyId());
        } else {
            a.setRelinkCount(a.getRelinkCount() + 1);
        }
        a.setEmail(email);
        a.setAccessToken(token.accessToken());
        if (token.refreshToken() != null) {
            a.setRefreshToken(token.refreshToken());
        }
        a.setExpiry(now.plusSeconds(token.expiresInSeconds()));
        a.setGrantedScopes(token.scope());
        a.setLinkedByUserId(s.getUserId());
        a.setLinkedAt(now);
        a.setStatus(a.getLastSuccessAt() == null ? GmailLinkStatus.INITIAL_SYNC : GmailLinkStatus.ACTIVE);
        a.setConsecutiveFailures(0);
        a.setLastErrorCode(null);
        a.setLastErrorAt(null);
        a.setNextSyncAt(now);
        GmailAccount saved = gmailAccountRepo.saveAndFlush(a);
        messageRepo.relink(s.getFamilyId(), email, saved.getId());
        return saved;
    }

    /** Đánh dấu state đã dùng (một lần) rồi đọc lại; rỗng nếu sai / hết hạn / đã dùng. */
    private Optional<GmailOAuthState> consume(String state) {
        if (state == null || state.isBlank()) {
            return Optional.empty();
        }
        return tx.execute(s -> stateRepo.markUsed(state) == 1 ? stateRepo.findById(state) : Optional.empty());
    }

    /** Người dùng có cấp quyền đọc Gmail không. */
    private static boolean hasReadonlyScope(String scope) {
        return scope != null && Arrays.asList(scope.split("\\s+")).contains(GoogleApiClient.GMAIL_READONLY);
    }

    /** Địa chỉ quay về trang Cài đặt kèm kết quả. */
    private static String redirect(String origin, OAuthResult result, Long linkId) {
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString(origin + "/")
                .queryParam("page", "settings")
                .queryParam("section", "gmail")
                .queryParam("gmailResult", result.name());
        if (linkId != null) {
            b.queryParam("linkId", linkId);
        }
        return b.build().toUriString();
    }

    /** Chuỗi ngẫu nhiên 32 byte cho state / code verifier. */
    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** PKCE S256: base64url(SHA-256(verifier)). */
    static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
