package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GoogleOAuthProperties;
import com.familyfinance.domain.enumtype.OAuthPurpose;
import com.familyfinance.dto.gmail.GmailLinkDTO;
import com.familyfinance.dto.gmail.OAuthStartRequest;
import com.familyfinance.service.gmail.GmailLinkService;
import com.familyfinance.service.gmail.GmailOAuthService;
import com.familyfinance.service.google.GoogleApiClient;
import com.familyfinance.service.google.GoogleApiClient.TokenResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 009 T043: liên kết Gmail qua Google — state một lần, gia đình từ state, địa chỉ quay về (FR-008–FR-014, R2a). */
class GmailOAuthIT extends GmailTestSupport {

    private static final String SCOPE = GoogleApiClient.GMAIL_READONLY;
    private static final String LAN = "http://192.168.10.45:5173";

    @Autowired
    GmailOAuthService oauth;

    @Autowired
    GmailLinkService links;

    @Autowired
    GoogleOAuthProperties props;

    private String savedClientId;
    private String savedSecret;

    @BeforeEach
    void configure() {
        savedClientId = props.getClientId();
        savedSecret = props.getClientSecret();
        props.setClientId("test-client");
        props.setClientSecret("test-secret");
        when(google.buildAuthUrl(anyString(), anyString(), any())).thenAnswer(inv ->
                "https://accounts.google.com/o/oauth2/v2/auth?state=" + inv.getArgument(0)
                        + "&code_challenge=" + inv.getArgument(1));
    }

    @AfterEach
    void restore() {
        props.setClientId(savedClientId);
        props.setClientSecret(savedSecret);
    }

    private static OAuthStartRequest req(OAuthPurpose purpose, Long linkId, String origin) {
        OAuthStartRequest r = new OAuthStartRequest();
        r.setPurpose(purpose);
        r.setLinkId(linkId);
        r.setReturnOrigin(origin);
        return r;
    }

    /** Bắt đầu liên kết và trả state. */
    private String start(OAuthPurpose purpose, Long linkId, String origin) {
        String url = oauth.start(req(purpose, linkId, origin)).getAuthUrl();
        assertThat(url).contains("code_challenge=");
        return UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("state");
    }

    private static Map<String, String> query(String redirect) {
        return UriComponentsBuilder.fromUriString(redirect).build().getQueryParams().toSingleValueMap();
    }

    private void googleReturns(String email, String scope, String refreshToken) {
        when(google.exchangeCode(anyString(), anyString())).thenReturn(new TokenResult("at-new", refreshToken, 3600, scope));
        when(google.getProfileEmail(anyString(), anyBoolean())).thenReturn(email);
    }

    @Test
    void connect_createsLinkForStateFamily_andReturnsToStartingOrigin() {
        UUID fam = newFamily();
        UUID user = newUser(fam);
        loginAs(user, fam);
        String email = mailbox();
        String state = start(OAuthPurpose.CONNECT, null, LAN + "/");
        assertThat(count("SELECT count(*) FROM gmail_oauth_states WHERE state = ? AND return_origin = ? AND code_verifier IS NOT NULL",
                state, LAN)).isEqualTo(1);

        googleReturns(email.toUpperCase(), SCOPE, "rt-1");
        String redirect = oauth.handleCallback(state, "code-1", null);

        assertThat(redirect).startsWith(LAN + "/?");
        Map<String, String> q = query(redirect);
        assertThat(q).containsEntry("page", "settings").containsEntry("section", "gmail").containsEntry("gmailResult", "CONNECTED");
        Long linkId = Long.valueOf(q.get("linkId"));
        assertThat(redirect).doesNotContain(email).doesNotContain("at-new");
        assertThat(jdbc.queryForObject("SELECT family_id FROM gmail_account WHERE id = ?", UUID.class, linkId)).isEqualTo(fam);
        assertThat(jdbc.queryForObject("SELECT email FROM gmail_account WHERE id = ?", String.class, linkId)).isEqualTo(email);
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_account WHERE id = ?", String.class, linkId)).isEqualTo("INITIAL_SYNC");

        // (c) dùng lại state → INVALID_STATE, về địa chỉ mặc định (không biết địa chỉ gốc nữa)
        String again = oauth.handleCallback(state, "code-1", null);
        assertThat(query(again)).containsEntry("gmailResult", "INVALID_STATE");
        assertThat(again).startsWith(props.getDefaultReturnOrigin());
    }

    @Test
    void expiredOrUnknownState_isRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        String state = start(OAuthPurpose.CONNECT, null, LAN);
        jdbc.update("UPDATE gmail_oauth_states SET expires_at = now() - interval '1 minute' WHERE state = ?", state);
        assertThat(query(oauth.handleCallback(state, "c", null))).containsEntry("gmailResult", "INVALID_STATE");
        assertThat(query(oauth.handleCallback("abc", "c", null))).containsEntry("gmailResult", "INVALID_STATE");
        verify(google, never()).exchangeCode(anyString(), anyString());
    }

    @Test
    void cancelled_missingScope_otherFamily() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);

        // (e) người dùng hủy trên Google
        String s1 = start(OAuthPurpose.CONNECT, null, LAN);
        assertThat(query(oauth.handleCallback(s1, null, "access_denied"))).containsEntry("gmailResult", "CANCELLED");

        // (f) thiếu quyền đọc email
        String s2 = start(OAuthPurpose.CONNECT, null, LAN);
        googleReturns(mailbox(), "openid", "rt");
        assertThat(query(oauth.handleCallback(s2, "c", null))).containsEntry("gmailResult", "MISSING_SCOPE");
        verify(google).revoke("at-new");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE family_id = ?", fam)).isZero();

        // (g) địa chỉ đã thuộc gia đình khác
        UUID other = newFamily();
        String taken = mailbox();
        newLink(other, taken);
        String s3 = start(OAuthPurpose.CONNECT, null, LAN);
        googleReturns(taken, SCOPE, "rt");
        assertThat(query(oauth.handleCallback(s3, "c", null))).containsEntry("gmailResult", "OWNED_BY_OTHER_FAMILY");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE family_id = ?", fam)).isZero();
    }

    @Test
    void connectSameEmailAgain_updatesExistingLink_keepsLabel() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        String email = mailbox();
        Long link = newLink(fam, email);
        jdbc.update("UPDATE gmail_account SET label = 'Gmail của mẹ' WHERE id = ?", link);

        String state = start(OAuthPurpose.CONNECT, null, LAN);
        googleReturns(email, SCOPE, null);
        Map<String, String> q = query(oauth.handleCallback(state, "c", null));
        assertThat(q).containsEntry("gmailResult", "CONNECTED").containsEntry("linkId", link.toString());
        assertThat(count("SELECT count(*) FROM gmail_account WHERE family_id = ?", fam)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT label FROM gmail_account WHERE id = ?", String.class, link)).isEqualTo("Gmail của mẹ");
        // Google không trả refresh token mới thì giữ token cũ
        assertThat(jdbc.queryForObject("SELECT refresh_token FROM gmail_account WHERE id = ?", String.class, link)).isEqualTo("rt");
    }

    @Test
    void reconnect_wrongEmailIsRejected_rightEmailRestoresLink_byOtherMember() {
        UUID fam = newFamily();
        UUID a = newUser(fam);
        UUID b = newUser(fam);
        String email = mailbox();
        Long link = newLink(fam, email);
        jdbc.update("UPDATE gmail_account SET status = 'NEEDS_RECONNECT', consecutive_failures = 7, linked_by_user_id = ? WHERE id = ?",
                a, link);

        loginAs(b, fam);
        // (i) chọn tài khoản Google khác
        String s1 = start(OAuthPurpose.RECONNECT, link, LAN);
        googleReturns(mailbox(), SCOPE, "rt-x");
        assertThat(query(oauth.handleCallback(s1, "c", null))).containsEntry("gmailResult", "EMAIL_MISMATCH");
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_account WHERE id = ?", String.class, link)).isEqualTo("NEEDS_RECONNECT");

        // (j) đúng địa chỉ
        String s2 = start(OAuthPurpose.RECONNECT, link, LAN);
        googleReturns(email, SCOPE, "rt-2");
        assertThat(query(oauth.handleCallback(s2, "c", null))).containsEntry("gmailResult", "RECONNECTED");
        assertThat(count("SELECT consecutive_failures FROM gmail_account WHERE id = ?", link)).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_account WHERE id = ?", String.class, link)).isIn("ACTIVE", "INITIAL_SYNC");

        // (o) người kết nối lại gần nhất = B, relinked = true
        GmailLinkDTO dto = links.list().stream().filter(l -> l.getId().equals(link)).findFirst().orElseThrow();
        assertThat(dto.getLinkedBy().getUserId()).isEqualTo(b);
        assertThat(dto.isRelinked()).isTrue();
    }

    @Test
    void startValidatesOriginAndConfiguration() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);

        // (m) địa chỉ không được phép
        assertThatThrownBy(() -> oauth.start(req(OAuthPurpose.CONNECT, null, "https://evil.example")))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("GMAIL_RETURN_ORIGIN_NOT_ALLOWED");

        // RECONNECT liên kết của gia đình khác
        Long foreign = newLink(newFamily(), mailbox());
        assertThatThrownBy(() -> oauth.start(req(OAuthPurpose.RECONNECT, foreign, LAN)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("GMAIL_LINK_NOT_FOUND");

        // (k) chưa cấu hình
        props.setClientSecret("");
        assertThatThrownBy(() -> oauth.start(req(OAuthPurpose.CONNECT, null, LAN)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("GMAIL_NOT_CONFIGURED");
        assertThat(query(oauth.handleCallback("x", "c", null))).containsEntry("gmailResult", "NOT_CONFIGURED");
        assertThat(links.overview().isConfigured()).isFalse();
        assertThat(List.of(count("SELECT count(*) FROM gmail_oauth_states WHERE family_id = ?", fam))).containsExactly(0);
    }
}
