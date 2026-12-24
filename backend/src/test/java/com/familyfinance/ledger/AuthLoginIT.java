package com.familyfinance.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T054 (US2): đăng nhập bằng tên / email, thông báo đồng nhất, khóa 5 lần (FR-011–FR-013). */
class AuthLoginIT extends AuthWebSupport {

    private UUID family;

    @BeforeEach
    void setUp() {
        family = newFamily();
    }

    private Res attempt(String id, String password) throws Exception {
        return post("/api/auth/login", null, Map.of("username", id, "password", password));
    }

    @Test
    void loginByEmailIgnoringCase() throws Exception {
        UUID u = newUser(family);
        setPassword(u, "matkhau2026");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, u);

        Res r = attempt(email.toUpperCase(), "matkhau2026");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("user").path("id").asText()).isEqualTo(u.toString());
        assertThat(jdbc.queryForObject("SELECT last_login_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, u))
                .isTrue();

        Res byName = attempt("  " + username(u).toUpperCase() + " ", "matkhau2026");
        assertThat(byName.status()).isEqualTo(200);
    }

    @Test
    void wrongPasswordAndUnknownUserGiveSameResponse() throws Exception {
        UUID u = newUser(family);
        setPassword(u, "matkhau2026");
        Res wrong = attempt(username(u), "sai-mat-khau1");
        Res unknown = attempt("khong-ton-tai-" + UUID.randomUUID(), "sai-mat-khau1");
        assertThat(wrong.status()).isEqualTo(401);
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(wrong.code()).isEqualTo("AUTH_001");
        assertThat(unknown.code()).isEqualTo("AUTH_001");
        assertThat(wrong.body().path("message").asText()).isEqualTo(unknown.body().path("message").asText());
    }

    @Test
    void fiveFailuresLock_evenCorrectPasswordIsRejected_thenUnlocksAfterExpiry() throws Exception {
        UUID u = newUser(family);
        setPassword(u, "matkhau2026");
        String name = username(u);
        for (int i = 0; i < 4; i++) {
            assertThat(attempt(name, "sai" + i + "xxxxx").code()).isEqualTo("AUTH_001");
        }
        Res fifth = attempt(name, "sai5xxxxxx");
        assertThat(fifth.status()).isEqualTo(429);
        assertThat(fifth.code()).isEqualTo("AUTH_LOCKED");
        assertThat(fifth.data().path("retryAfterSeconds").asLong()).isBetween(890L, 900L);

        Res correct = attempt(name, "matkhau2026");
        assertThat(correct.status()).isEqualTo(429);

        // Hết 15 phút (giả lập): khóa mở, đăng nhập đúng xóa bộ đếm.
        jdbc.update("UPDATE auth_throttle SET locked_until = now() - interval '1 second', "
                + "window_started_at = now() - interval '16 minutes' WHERE key = ?", "login:user:" + u);
        assertThat(attempt(name, "matkhau2026").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_throttle WHERE key = ?", Integer.class,
                "login:user:" + u)).isZero();
    }

    @Test
    void switchingBetweenUsernameAndEmailDoesNotBypassLock() throws Exception {
        UUID u = newUser(family);
        setPassword(u, "matkhau2026");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, u);
        for (int i = 0; i < 3; i++) {
            attempt(username(u), "sai" + i + "xxxxx");
        }
        attempt(email, "sai3xxxxxx");
        assertThat(attempt(email, "sai4xxxxxx").code()).isEqualTo("AUTH_LOCKED");
    }

    @Test
    void unknownUserIsAlsoLocked() throws Exception {
        String ghost = "ghost-" + UUID.randomUUID();
        Res last = null;
        for (int i = 0; i < 5; i++) {
            last = attempt(ghost, "sai" + i + "xxxxx");
        }
        assertThat(last.status()).isEqualTo(429);
        assertThat(last.code()).isEqualTo("AUTH_LOCKED");
    }
}
