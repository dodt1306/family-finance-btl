package com.familyfinance.ledger;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T034: lớp bảo vệ API tài chính (FR-006, research R3, R13). */
class FamilyAccessIT extends AuthWebSupport {

    @Test
    void noToken_returns401AuthRequired() throws Exception {
        Res r = get("/api/accounts", null);
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("AUTH_REQUIRED");
    }

    @Test
    void garbageToken_returns401SessionExpired() throws Exception {
        Res r = get("/api/accounts", "not-a-jwt");
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("AUTH_SESSION_EXPIRED");
    }

    @Test
    void legacyTokenWithoutSessionId_returns401SessionExpired() throws Exception {
        UUID family = newFamily();
        UUID user = newUser(family);
        String legacy = Jwts.builder()
                .subject(username(user))
                .claim("userId", user.toString())
                .claim("familyId", family.toString())
                .claim("role", "MEMBER")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(TestSecrets.JWT_SECRET)))
                .compact();
        Res r = get("/api/accounts", legacy);
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("AUTH_SESSION_EXPIRED");
    }

    @Test
    void userWithoutFamily_isBlockedFromFinancialApis_butCanReadMe() throws Exception {
        UUID user = newUserWithoutFamily();
        String token = tokenFor(user);

        Res accounts = get("/api/accounts", token);
        assertThat(accounts.status()).isEqualTo(403);
        assertThat(accounts.code()).isEqualTo("FAMILY_REQUIRED");

        Res me = get("/api/auth/me", token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("hasFamily").asBoolean()).isFalse();
        assertThat(me.data().has("familyId")).isFalse();
    }

    /** 010 T115 (FR-042): /api/reports/balance từng đọc được số dư của gia đình khác. */
    @Test
    void reportBalance_rejectsOtherFamily() throws Exception {
        UUID mine = newFamily();
        UUID other = newFamily();
        newAccount(other, "CASH", "Ví nhà khác");
        String token = tokenFor(newUser(mine));

        Res cross = get("/api/reports/balance?familyId=" + other, token);
        assertThat(cross.status()).isEqualTo(400);
        assertThat(cross.code()).isEqualTo("TX_FAMILY_MISMATCH");

        Res own = get("/api/reports/balance?familyId=" + mine, token);
        assertThat(own.status()).isEqualTo(200);
    }

    @Test
    void familyMember_canReadFinancialApis() throws Exception {
        UUID family = newFamily();
        UUID user = newUser(family);
        String token = tokenFor(user);

        Res accounts = get("/api/accounts", token);
        assertThat(accounts.status()).isEqualTo(200);

        Res me = get("/api/auth/me", token);
        assertThat(me.data().path("familyId").asText()).isEqualTo(family.toString());
        assertThat(me.data().path("hasFamily").asBoolean()).isTrue();
    }
}
