package com.familyfinance.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T111 (US6): hồ sơ cá nhân (FR-038). */
@Import(RecordingMailGateway.class)
class ProfileIT extends AuthWebSupport {

    private UUID family;
    private UUID user;
    private String token;
    private String oldEmail;

    @BeforeEach
    void setUp() throws Exception {
        family = newFamily();
        user = newUser(family);
        token = tokenFor(user);
        oldEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, user);
        RecordingMailGateway.SENT.clear();
    }

    @Test
    void displayNameShowsInMembers() throws Exception {
        Res r = patch("/api/auth/me", token, Map.of("displayName", "  Bố Đô "));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("displayName").asText()).isEqualTo("Bố Đô");

        String adminToken = tokenFor(newAdmin(family));
        Res members = get("/api/families/current/members", adminToken);
        boolean found = false;
        for (var m : members.data()) {
            if (m.path("userId").asText().equals(user.toString())) {
                assertThat(m.path("displayName").asText()).isEqualTo("Bố Đô");
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void changeEmailRequiresCorrectPassword_andNotifiesOldAddress() throws Exception {
        String newEmail = "moi-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        Res missing = patch("/api/auth/me", token, Map.of("email", newEmail));
        assertThat(missing.status()).isEqualTo(400);
        assertThat(missing.code()).isEqualTo("AUTH_CURRENT_PASSWORD_REQUIRED");

        Res wrong = patch("/api/auth/me", token, Map.of("email", newEmail, "currentPassword", "sai-mat-khau1"));
        assertThat(wrong.code()).isEqualTo("AUTH_007");

        Res ok = patch("/api/auth/me", token, Map.of("email", newEmail, "currentPassword", "matkhau2026"));
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.data().path("email").asText()).isEqualTo(newEmail);
        for (int i = 0; i < 50 && RecordingMailGateway.to(oldEmail).isEmpty(); i++) {
            Thread.sleep(100);
        }
        assertThat(RecordingMailGateway.to(oldEmail)).hasSize(1);
        assertThat(RecordingMailGateway.to(oldEmail).get(0).text()).contains("mo***@example.com").doesNotContain(newEmail);
    }

    @Test
    void emailTakenByAnotherAccount() throws Exception {
        UUID other = newUser(family);
        String otherEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, other);
        Res r = patch("/api/auth/me", token, Map.of("email", otherEmail.toUpperCase(), "currentPassword", "matkhau2026"));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("AUTH_EMAIL_TAKEN");
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, user)).isEqualTo(oldEmail);
    }

    @Test
    void sameEmailDifferentCaseNeedsNoPassword() throws Exception {
        Res r = patch("/api/auth/me", token, Map.of("email", oldEmail.toUpperCase()));
        assertThat(r.status()).isEqualTo(200);
    }

    @Test
    void needsEmailForLegacyAccount() throws Exception {
        jdbc.update("UPDATE users SET email = NULL WHERE id = ?", user);
        assertThat(get("/api/auth/me", token).data().path("needsEmail").asBoolean()).isTrue();
    }
}
