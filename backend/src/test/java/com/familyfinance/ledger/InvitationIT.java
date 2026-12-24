package com.familyfinance.ledger;

import com.familyfinance.service.auth.AuthMaintenanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T064 (US3): lời mời (FR-019–FR-026, research R8). */
class InvitationIT extends AuthWebSupport {

    @Autowired
    private AuthMaintenanceService maintenance;

    private UUID family;
    private UUID admin;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        family = newFamily();
        admin = newAdmin(family);
        adminToken = tokenFor(admin);
        jdbc.update("DELETE FROM auth_throttle WHERE key LIKE 'invite:%'");
    }

    private Res invite(String token, String note) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("note", note);
        return post("/api/families/current/invitations", token, body);
    }

    private String code(Res r) {
        return r.data().path("code").asText();
    }

    @Test
    void adminCreatesInvitation_idempotentByRequestId() throws Exception {
        String requestId = UUID.randomUUID().toString();
        Res r = post("/api/families/current/invitations", adminToken, Map.of("note", "Mẹ", "requestId", requestId));
        assertThat(r.status()).isEqualTo(201);
        assertThat(r.data().path("status").asText()).isEqualTo("PENDING");
        assertThat(r.data().path("role").asText()).isEqualTo("MEMBER");
        assertThat(code(r)).matches("^[A-HJ-KM-NP-Z2-9]{8}$");
        assertThat(jdbc.queryForObject("SELECT expires_at - created_at FROM family_invitations WHERE code = ?",
                org.postgresql.util.PGInterval.class, code(r)).getDays()).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM family_activities WHERE family_id = ? AND type = 'INVITATION_CREATED'",
                Integer.class, family)).isEqualTo(1);

        Res again = post("/api/families/current/invitations", adminToken, Map.of("note", "Mẹ", "requestId", requestId));
        assertThat(again.data().path("id").asText()).isEqualTo(r.data().path("id").asText());

        Res list = get("/api/families/current/invitations", adminToken);
        assertThat(list.data()).hasSize(1);
    }

    @Test
    void memberCannotInvite() throws Exception {
        String memberToken = tokenFor(newUser(family));
        Res r = invite(memberToken, "x");
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo("FAMILY_ADMIN_REQUIRED");
    }

    @Test
    void limitOf20Pending() throws Exception {
        for (int i = 0; i < 20; i++) {
            assertThat(invite(adminToken, "n" + i).status()).isEqualTo(201);
        }
        Res r = invite(adminToken, "21");
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("INVITATION_LIMIT_REACHED");
    }

    @Test
    void previewForAnonymousAndViewers() throws Exception {
        String c = code(invite(adminToken, "Mẹ"));
        Res anon = get("/api/invitations/" + c.substring(0, 4).toLowerCase() + "-" + c.substring(4).toLowerCase(), null);
        assertThat(anon.status()).isEqualTo(200);
        assertThat(anon.data().path("familyName").asText()).startsWith("F-");
        assertThat(anon.data().has("inviterName")).isTrue();
        assertThat(anon.data().has("viewer")).isFalse();

        String noFamily = tokenFor(newUserWithoutFamily());
        assertThat(get("/api/invitations/" + c, noFamily).data().path("viewer").path("status").asText()).isEqualTo("NO_FAMILY");
        assertThat(get("/api/invitations/" + c, adminToken).data().path("viewer").path("status").asText()).isEqualTo("SAME_FAMILY");
        String other = tokenFor(newUser(newFamily()));
        Res o = get("/api/invitations/" + c, other);
        assertThat(o.data().path("viewer").path("status").asText()).isEqualTo("OTHER_FAMILY");
        assertThat(o.data().path("viewer").path("familyName").asText()).isNotBlank();
    }

    @Test
    void acceptJoinsWithRole_thenCodeIsUsed() throws Exception {
        String c = code(post("/api/families/current/invitations", adminToken, Map.of("role", "ADMIN", "note", "Bố")));
        UUID joiner = newUserWithoutFamily();
        String t = tokenFor(joiner);
        Res r = post("/api/invitations/" + c + "/accept", t, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("familyId").asText()).isEqualTo(family.toString());
        assertThat(r.data().path("role").asText()).isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("SELECT status FROM family_invitations WHERE code = ?", String.class, c)).isEqualTo("USED");
        assertThat(jdbc.queryForObject("SELECT used_by FROM family_invitations WHERE code = ?", UUID.class, c)).isEqualTo(joiner);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM family_activities WHERE family_id = ? AND type = 'MEMBER_JOINED' "
                + "AND target_user_id = ?", Integer.class, family, joiner)).isEqualTo(1);
        // Token cũ giờ dùng được API tài chính (vai trò đọc từ DB mỗi request).
        assertThat(get("/api/accounts", t).status()).isEqualTo(200);

        Res again = post("/api/invitations/" + c + "/accept", tokenFor(newUserWithoutFamily()), null);
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("INVITATION_USED");
    }

    @Test
    void revokedExpiredAndMissing() throws Exception {
        Res inv = invite(adminToken, "thu hồi");
        assertThat(delete("/api/families/current/invitations/" + inv.data().path("id").asText(), adminToken).status())
                .isEqualTo(200);
        String t = tokenFor(newUserWithoutFamily());
        assertThat(post("/api/invitations/" + code(inv) + "/accept", t, null).code()).isEqualTo("INVITATION_REVOKED");

        String expired = code(invite(adminToken, "hết hạn"));
        jdbc.update("UPDATE family_invitations SET expires_at = now() - interval '1 minute' WHERE code = ?", expired);
        assertThat(post("/api/invitations/" + expired + "/accept", t, null).code()).isEqualTo("INVITATION_EXPIRED");
        assertThat(get("/api/invitations/" + expired, null).data().path("status").asText()).isEqualTo("EXPIRED");

        Res missing = post("/api/invitations/ABCDEFGH/accept", t, null);
        assertThat(missing.status()).isEqualTo(404);
        assertThat(missing.code()).isEqualTo("INVITATION_NOT_FOUND");
    }

    @Test
    void memberOfOtherFamilyCannotAccept_invitationStaysPending() throws Exception {
        String c = code(invite(adminToken, "x"));
        Res r = post("/api/invitations/" + c + "/accept", tokenFor(newUser(newFamily())), null);
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("FAMILY_ALREADY_MEMBER");
        assertThat(r.data().path("familyName").asText()).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT status FROM family_invitations WHERE code = ?", String.class, c)).isEqualTo("PENDING");

        Res same = post("/api/invitations/" + c + "/accept", adminToken, null);
        assertThat(same.code()).isEqualTo("FAMILY_ALREADY_IN_THIS_FAMILY");
    }

    @Test
    void concurrentAcceptOnlyOneWins() throws Exception {
        String c = code(invite(adminToken, "x"));
        String t1 = tokenFor(newUserWithoutFamily());
        String t2 = tokenFor(newUserWithoutFamily());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Integer>> results = new ArrayList<>();
        for (String t : List.of(t1, t2)) {
            Callable<Integer> task = () -> {
                start.await();
                return post("/api/invitations/" + c + "/accept", t, null).status();
            };
            results.add(pool.submit(task));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) {
            statuses.add(f.get());
        }
        pool.shutdown();
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    void registerWithInvitation_andInvalidCodeCreatesNoUser() throws Exception {
        String c = code(invite(adminToken, "Con"));
        String u = "inv" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> form = new HashMap<>(Map.of("displayName", "Con", "username", u, "email", u + "@example.com",
                "password", "abcd1234", "invitationCode", c.toLowerCase()));
        Res r = post("/api/auth/register", null, form);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("user").path("hasFamily").asBoolean()).isTrue();
        assertThat(r.data().path("familyId").asText()).isEqualTo(family.toString());

        String u2 = "inv" + UUID.randomUUID().toString().substring(0, 8);
        form = new HashMap<>(Map.of("displayName", "X", "username", u2, "email", u2 + "@example.com",
                "password", "abcd1234", "invitationCode", c));
        Res used = post("/api/auth/register", null, form);
        assertThat(used.status()).isEqualTo(409);
        assertThat(used.code()).isEqualTo("INVITATION_USED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE username = ?", Integer.class, u2)).isZero();
    }

    @Test
    void guessingIsLockedAfter10Failures() throws Exception {
        String t = tokenFor(newUserWithoutFamily());
        Res last = null;
        for (int i = 0; i < 11; i++) {
            last = get("/api/invitations/ABCDEF" + "GH".charAt(i % 2) + "Z", t);
        }
        assertThat(last.status()).isEqualTo(429);
        assertThat(last.code()).isEqualTo("INVITATION_ATTEMPTS_LOCKED");
    }

    @Test
    void schedulerExpiresAndLogsSystemActivity() throws Exception {
        Res inv = invite(adminToken, "Cô Ba");
        jdbc.update("UPDATE family_invitations SET expires_at = now() - interval '2 hours' WHERE code = ?", code(inv));
        assertThat(maintenance.expireInvitations()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM family_invitations WHERE code = ?", String.class, code(inv)))
                .isEqualTo("EXPIRED");
        Map<String, Object> act = jdbc.queryForMap("""
                SELECT actor_user_id, details->>'note' AS note, occurred_at = i.expires_at AS same_time
                FROM family_activities a JOIN family_invitations i ON i.id = a.invitation_id
                WHERE i.code = ? AND a.type = 'INVITATION_EXPIRED'""", code(inv));
        assertThat(act.get("actor_user_id")).isNull();
        assertThat(act.get("note")).isEqualTo("Cô Ba");
        assertThat(act.get("same_time")).isEqualTo(true);
    }

    @Test
    void familyAndMembersEndpoints() throws Exception {
        UUID m = newUser(family);
        Res fam = get("/api/families/current", adminToken);
        assertThat(fam.data().path("memberCount").asLong()).isEqualTo(2);
        assertThat(fam.data().path("myRole").asText()).isEqualTo("ADMIN");
        assertThat(fam.data().has("pendingInvitationCount")).isTrue();

        Res memberView = get("/api/families/current", tokenFor(m));
        assertThat(memberView.data().has("pendingInvitationCount")).isFalse();

        Res members = get("/api/families/current/members", adminToken);
        assertThat(members.data()).hasSize(2);
        assertThat(members.data().get(0).path("role").asText()).isEqualTo("ADMIN");
        assertThat(members.data().get(0).path("isMe").asBoolean()).isTrue();
    }
}
