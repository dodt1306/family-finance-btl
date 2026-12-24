package com.familyfinance.service.google;

import com.familyfinance.config.GoogleOAuthProperties;
import com.familyfinance.service.gmail.GoogleErrorClassifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 009 research R17: mọi lời gọi Google gom về một chỗ (đổi code, làm mới / thu hồi token, đọc hộp thư).
 * Lỗi được phân loại qua {@link GoogleErrorClassifier}. Không bao giờ ghi token ra log; token đi qua header.
 */
@Component
public class GoogleApiClient {

    public static final String GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly";

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String REVOKE_URL = "https://oauth2.googleapis.com/revoke";
    private static final String GMAIL_API = "https://gmail.googleapis.com/gmail/v1/users/me";

    private final GoogleOAuthProperties props;
    private final RestClient rest;

    /** Tạo HTTP client với thời gian chờ kết nối 5 giây, đọc 20 giây. */
    public GoogleApiClient(GoogleOAuthProperties props, RestClient.Builder builder) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.rest = builder.clone().requestFactory(factory).build();
    }

    /** Kết quả đổi code / làm mới token. refreshToken có thể null khi làm mới. */
    public record TokenResult(String accessToken, String refreshToken, long expiresInSeconds, String scope) {
    }

    /** Địa chỉ trang đồng ý của Google (OAuth 2.0 + PKCE, chỉ quyền đọc Gmail). */
    public String buildAuthUrl(String state, String codeChallenge, String loginHint) {
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString(AUTH_URL)
                .queryParam("client_id", props.getClientId())
                .queryParam("redirect_uri", props.getRedirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", GMAIL_READONLY)
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "false")
                .queryParam("state", state)
                .queryParam("code_challenge", codeChallenge)
                .queryParam("code_challenge_method", "S256");
        if (loginHint != null && !loginHint.isBlank()) {
            b.queryParam("login_hint", loginHint);
        }
        return b.encode().build().toUriString();
    }

    /** Gọi Google đổi mã xác thực lấy access token và refresh token. */
    public TokenResult exchangeCode(String code, String codeVerifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("code", code);
        form.add("client_id", props.getClientId());
        form.add("client_secret", props.getClientSecret());
        form.add("redirect_uri", props.getRedirectUri());
        form.add("grant_type", "authorization_code");
        form.add("code_verifier", codeVerifier);
        return token(form);
    }

    /** Gọi Google lấy access token mới bằng refresh token. */
    public TokenResult refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", props.getClientId());
        form.add("client_secret", props.getClientSecret());
        form.add("refresh_token", refreshToken);
        form.add("grant_type", "refresh_token");
        return token(form);
    }

    /** Thu hồi quyền phía Google. Trả false khi lỗi (không ném): hủy liên kết vẫn tiếp tục. */
    public boolean revoke(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("token", token);
            rest.post().uri(REVOKE_URL).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().toBodilessEntity();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Địa chỉ Gmail của chủ token (chữ thường). */
    public String getProfileEmail(String accessToken, boolean justRefreshed) {
        JsonNode body = call(() -> rest.get().uri(GMAIL_API + "/profile")
                .headers(h -> h.setBearerAuth(accessToken))
                .retrieve().body(JsonNode.class), justRefreshed);
        String email = body == null ? null : body.path("emailAddress").asText(null);
        return email == null ? null : email.toLowerCase();
    }

    /** Liệt kê mã email khớp truy vấn, đọc mọi trang, dừng ở maxIds (research R7). */
    public List<String> listMessageIds(String accessToken, String query, int maxIds, boolean justRefreshed) {
        List<String> ids = new ArrayList<>();
        String pageToken = null;
        do {
            UriComponentsBuilder b = UriComponentsBuilder.fromUriString(GMAIL_API + "/messages")
                    .queryParam("q", query)
                    .queryParam("maxResults", 500);
            if (pageToken != null) {
                b.queryParam("pageToken", pageToken);
            }
            URI uri = b.encode().build().toUri();
            JsonNode body = call(() -> rest.get().uri(uri)
                    .headers(h -> h.setBearerAuth(accessToken))
                    .retrieve().body(JsonNode.class), justRefreshed);
            if (body == null) {
                break;
            }
            for (JsonNode m : body.path("messages")) {
                ids.add(m.path("id").asText());
                if (ids.size() >= maxIds) {
                    return ids;
                }
            }
            pageToken = body.path("nextPageToken").asText(null);
        } while (pageToken != null && !pageToken.isBlank());
        return ids;
    }

    /** Nội dung đầy đủ của một email (format=full). */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getMessage(String accessToken, String id) {
        return call(() -> rest.get().uri(GMAIL_API + "/messages/{id}?format=full", id)
                .headers(h -> h.setBearerAuth(accessToken))
                .retrieve().body(Map.class), false);
    }

    /* ----------------------------------------------------------------- */

    /** Gửi yêu cầu tới token endpoint và phân loại lỗi trả về. */
    private TokenResult token(MultiValueMap<String, String> form) {
        JsonNode body;
        try {
            body = rest.post().uri(TOKEN_URL).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw GoogleErrorClassifier.classify(e.getStatusCode().value(), e.getResponseBodyAsString(), true, false);
        } catch (ResourceAccessException e) {
            throw GoogleErrorClassifier.network(e);
        }
        if (body == null || body.path("access_token").isMissingNode()) {
            throw GoogleErrorClassifier.classify(500, "empty token response", true, false);
        }
        return new TokenResult(
                body.path("access_token").asText(),
                body.hasNonNull("refresh_token") ? body.path("refresh_token").asText() : null,
                body.path("expires_in").asLong(3600),
                body.path("scope").asText(""));
    }

    /** Bọc lời gọi API Google để đổi lỗi HTTP / mạng thành GoogleApiException. */
    private static <T> T call(Supplier<T> request, boolean justRefreshed) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw GoogleErrorClassifier.classify(e.getStatusCode().value(), e.getResponseBodyAsString(), false, justRefreshed);
        } catch (ResourceAccessException e) {
            throw GoogleErrorClassifier.network(e);
        }
    }
}
