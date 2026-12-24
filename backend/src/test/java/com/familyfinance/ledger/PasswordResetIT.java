package com.familyfinance.ledger;

import com.familyfinance.service.auth.PasswordResetService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T099 (US5): quên mật khẩu qua email (FR-035–FR-037, SC-011). */
@Import(RecordingMailGateway.class)
class PasswordResetIT extends AuthWebSupport {

    private static final Pattern RESET = Pattern.compile("\\?reset=([A-Za-z0-9_-]+)");

    @Autowired
    private PasswordResetService resetService;

    private UUID user;
    private String email;
    private String name;

    @BeforeEach
    void setUp() {
        user = newUser(newFamily());
        setPassword(user, "matkhau2026");
        email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, user);
        name = username(user);
        RecordingMailGateway.SENT.clear();
        RecordingMailGateway.FAIL_NEXT.set(false);
    }

    /** Gửi yêu cầu qua HTTP (trả ngay) rồi chờ phần bất đồng bộ xong: đợi tối đa 5 giây. */
    private Res forgot(String address) throws Exception {
        return post("/api/auth/password/forgot", null, Map.of("email", address, "appOrigin", "http://localhost:5173"));
    }

    private void awaitMails(String address, int count) throws InterruptedException {
        for (int i = 0; i < 50 && RecordingMailGateway.to(address).size() < count; i++) {
            Thread.sleep(100);
        }
    }

    private String lastToken(String address) {
        List<RecordingMailGateway.Sent> mails = RecordingMailGateway.to(address).stream()
                .filter(m -> m.text().contains("?reset=")).toList();
        Matcher m = RESET.matcher(mails.get(mails.size() - 1).text());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    @Test
    void sameResponseForKnownAndUnknownEmail_mailOnlyForKnown() throws Exception {
        Res known = forgot(email);
        Res unknown = forgot("khong-ton-tai-" + UUID.randomUUID() + "@example.com");
        assertThat(known.status()).isEqualTo(200);
        assertThat(unknown.status()).isEqualTo(200);
        assertThat(known.body().toString()).isEqualTo(unknown.body().toString());
        awaitMails(email, 1);
        assertThat(RecordingMailGateway.to(email)).hasSize(1);
        assertThat(RecordingMailGateway.to(email).get(0).text()).contains("?reset=", name);
        assertThat(RecordingMailGateway.SENT).hasSize(1);
    }

    @Test
    void resetFlow_revokesSessions_unlocks_andNotifies() throws Exception {
        String oldSession = login(name, "matkhau2026", true);
        jdbc.update("INSERT INTO auth_throttle (key, attempts, window_started_at, locked_until) "
                + "VALUES (?, 5, now(), now() + interval '15 minutes')", "login:user:" + user);

        resetService.process(email.toLowerCase(), "http://localhost:5173", "127.0.0.1");
        String token = lastToken(email);

        Res status = get("/api/auth/password/reset/" + token, null);
        assertThat(status.data().path("status").asText()).isEqualTo("VALID");
        assertThat(status.data().path("username").asText()).isEqualTo(name);
        assertThat(get("/api/auth/password/reset/khongcotoken", null).data().path("status").asText()).isEqualTo("NOT_FOUND");

        Res weak = post("/api/auth/password/reset", null, Map.of("token", token, "newPassword", "abc"));
        assertThat(weak.code()).isEqualTo("PASSWORD_TOO_WEAK");
        assertThat(get("/api/auth/password/reset/" + token, null).data().path("status").asText()).isEqualTo("VALID");

        Res ok = post("/api/auth/password/reset", null, Map.of("token", token, "newPassword", "moi20262026"));
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.data().path("username").asText()).isEqualTo(name);

        assertThat(post("/api/auth/login", null, Map.of("username", name, "password", "matkhau2026")).code())
                .isEqualTo("AUTH_001");
        assertThat(login(name, "moi20262026", false)).isNotBlank();
        assertThat(get("/api/auth/me", oldSession).code()).isEqualTo("AUTH_SESSION_REVOKED");
        awaitMails(email, 2);
        assertThat(RecordingMailGateway.to(email)).anyMatch(m -> m.subject().contains("vừa được thay đổi"));

        Res reuse = post("/api/auth/password/reset", null, Map.of("token", token, "newPassword", "khac20262026"));
        assertThat(reuse.status()).isEqualTo(409);
        assertThat(reuse.code()).isEqualTo("RESET_TOKEN_USED");
    }

    @Test
    void newerRequestSupersedes_andExpiredIsRejected() throws Exception {
        resetService.process(email.toLowerCase(), "http://localhost:5173", "127.0.0.1");
        String first = lastToken(email);
        resetService.process(email.toLowerCase(), "http://localhost:5173", "127.0.0.1");
        String second = lastToken(email);
        assertThat(second).isNotEqualTo(first);
        assertThat(post("/api/auth/password/reset", null, Map.of("token", first, "newPassword", "moi20262026")).code())
                .isEqualTo("RESET_TOKEN_SUPERSEDED");

        jdbc.update("UPDATE password_reset_tokens SET expires_at = now() - interval '1 minute' WHERE user_id = ? "
                + "AND status = 'PENDING'", user);
        assertThat(get("/api/auth/password/reset/" + second, null).data().path("status").asText()).isEqualTo("EXPIRED");
        assertThat(post("/api/auth/password/reset", null, Map.of("token", second, "newPassword", "moi20262026")).code())
                .isEqualTo("RESET_TOKEN_EXPIRED");
    }

    @Test
    void atMostThreeMailsPerHour_failedSendNotCounted() throws Exception {
        RecordingMailGateway.FAIL_NEXT.set(true);
        resetService.process(email.toLowerCase(), "http://localhost:5173", "127.0.0.1");
        assertThat(jdbc.queryForObject("SELECT mail_status FROM password_reset_tokens WHERE user_id = ? "
                + "ORDER BY created_at DESC LIMIT 1", String.class, user)).isEqualTo("FAILED");
        for (int i = 0; i < 4; i++) {
            resetService.process(email.toLowerCase(), "http://localhost:5173", "127.0.0.1");
        }
        assertThat(RecordingMailGateway.to(email)).hasSize(3);
    }

    @Test
    void disallowedOriginFallsBackToDefault() throws Exception {
        resetService.process(email.toLowerCase(), "https://evil.example", "127.0.0.1");
        assertThat(RecordingMailGateway.to(email).get(0).text()).doesNotContain("evil.example");
    }

    @Test
    void changePasswordSendsNotification() throws Exception {
        String token = login(name, "matkhau2026", false);
        assertThat(post("/api/auth/change-password", token,
                Map.of("oldPassword", "matkhau2026", "newPassword", "moi20262026")).status()).isEqualTo(200);
        awaitMails(email, 1);
        assertThat(RecordingMailGateway.to(email)).anyMatch(m -> m.subject().contains("vừa được thay đổi"));
    }
}
