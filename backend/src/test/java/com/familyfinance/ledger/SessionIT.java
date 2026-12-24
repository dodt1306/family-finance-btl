package com.familyfinance.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T055 (US2): phiên thu hồi được (FR-014, FR-016, FR-017; research R1). */
class SessionIT extends AuthWebSupport {

    private UUID user;
    private String name;

    @BeforeEach
    void setUp() {
        user = newUser(newFamily());
        setPassword(user, "matkhau2026");
        name = username(user);
    }

    private Instant latestExpiry() {
        return jdbc.queryForObject("SELECT expires_at FROM user_sessions WHERE user_id = ? ORDER BY created_at DESC LIMIT 1",
                OffsetDateTime.class, user).toInstant();
    }

    @Test
    void rememberMeLasts30Days_otherwise24Hours() throws Exception {
        Res remembered = post("/api/auth/login", null, Map.of("username", name, "password", "matkhau2026", "rememberMe", true));
        assertThat(remembered.data().path("expiresIn").asLong()).isEqualTo(Duration.ofDays(30).toSeconds());
        assertThat(Duration.between(Instant.now(), latestExpiry()).toDays()).isBetween(29L, 30L);

        Res plain = post("/api/auth/login", null, Map.of("username", name, "password", "matkhau2026"));
        assertThat(plain.data().path("expiresIn").asLong()).isEqualTo(Duration.ofHours(24).toSeconds());
        assertThat(Duration.between(Instant.now(), latestExpiry()).toHours()).isBetween(23L, 24L);
    }

    @Test
    void expiredSessionIsRejected() throws Exception {
        String token = login(name, "matkhau2026", false);
        jdbc.update("UPDATE user_sessions SET expires_at = now() - interval '1 minute' WHERE user_id = ?", user);
        Res r = get("/api/auth/me", token);
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("AUTH_SESSION_EXPIRED");
    }

    @Test
    void logoutRevokesCurrentSession_andIsIdempotent() throws Exception {
        String token = login(name, "matkhau2026", false);
        assertThat(post("/api/auth/logout", token, null).status()).isEqualTo(200);
        Res me = get("/api/auth/me", token);
        assertThat(me.status()).isEqualTo(401);
        assertThat(me.code()).isEqualTo("AUTH_SESSION_REVOKED");
        assertThat(post("/api/auth/logout", token, null).status()).isEqualTo(200);
        assertThat(post("/api/auth/logout", null, null).status()).isEqualTo(200);
    }

    @Test
    void logoutOthersKeepsCurrentSession() throws Exception {
        String a = login(name, "matkhau2026", false);
        String b = login(name, "matkhau2026", true);
        String c = login(name, "matkhau2026", false);

        Res r = post("/api/auth/logout-others", a, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("revoked").asInt()).isEqualTo(2);

        assertThat(get("/api/auth/me", a).status()).isEqualTo(200);
        assertThat(get("/api/auth/me", b).code()).isEqualTo("AUTH_SESSION_REVOKED");
        assertThat(get("/api/auth/me", c).code()).isEqualTo("AUTH_SESSION_REVOKED");
    }

    @Test
    void changePassword_validatesAndRevokesOtherSessions() throws Exception {
        String a = login(name, "matkhau2026", false);
        String b = login(name, "matkhau2026", false);

        Res wrongOld = post("/api/auth/change-password", a, Map.of("oldPassword", "sai-roi-123", "newPassword", "moi20262026"));
        assertThat(wrongOld.status()).isEqualTo(400);
        assertThat(wrongOld.code()).isEqualTo("AUTH_007");

        Res weak = post("/api/auth/change-password", a, Map.of("oldPassword", "matkhau2026", "newPassword", "abcdefgh"));
        assertThat(weak.status()).isEqualTo(400);
        assertThat(weak.code()).isEqualTo("PASSWORD_TOO_WEAK");

        Res ok = post("/api/auth/change-password", a, Map.of("oldPassword", "matkhau2026", "newPassword", "moi20262026"));
        assertThat(ok.status()).isEqualTo(200);
        assertThat(get("/api/auth/me", a).status()).isEqualTo(200);
        assertThat(get("/api/auth/me", b).code()).isEqualTo("AUTH_SESSION_REVOKED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_sessions WHERE user_id = ? AND revoke_reason = 'PASSWORD_CHANGED'",
                Integer.class, user)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT password_changed_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, user))
                .isTrue();

        assertThat(login(name, "moi20262026", false)).isNotBlank();
    }
}
