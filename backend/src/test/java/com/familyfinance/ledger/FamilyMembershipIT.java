package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.service.TransactionService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T083 (US4): quản lý thành viên, vai trò, rời / giải tán gia đình, nhật ký (FR-027–FR-034). */
class FamilyMembershipIT extends AuthWebSupport {

    private UUID family;
    private UUID admin;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        family = newFamily();
        admin = newAdmin(family);
        adminToken = tokenFor(admin);
    }

    private int activities(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM family_activities WHERE family_id = ? AND type = ?",
                Integer.class, family, type);
    }

    @Test
    void renameByAdminOnly() throws Exception {
        Res r = patch("/api/families/current", adminToken, Map.of("name", "  Nhà Đỗ  "));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("name").asText()).isEqualTo("Nhà Đỗ");
        assertThat(activities("FAMILY_RENAMED")).isEqualTo(1);

        Res member = patch("/api/families/current", tokenFor(newUser(family)), Map.of("name", "Khác"));
        assertThat(member.status()).isEqualTo(403);
        assertThat(member.code()).isEqualTo("FAMILY_ADMIN_REQUIRED");

        Res tooShort = patch("/api/families/current", adminToken, Map.of("name", "A"));
        assertThat(tooShort.code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void promoteTakesEffectWithoutReLogin_andSameRoleIsNoop() throws Exception {
        UUID b = newUser(family);
        String bToken = tokenFor(b);
        assertThat(post("/api/families/current/invitations", bToken, Map.of()).status()).isEqualTo(403);

        Res r = patch("/api/families/current/members/" + b + "/role", adminToken, Map.of("role", "ADMIN"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("role").asText()).isEqualTo("ADMIN");
        assertThat(activities("ROLE_CHANGED")).isEqualTo(1);
        // FR-033: token cũ của B dùng được quyền Quản trị ngay.
        assertThat(post("/api/families/current/invitations", bToken, Map.of()).status()).isEqualTo(201);

        patch("/api/families/current/members/" + b + "/role", adminToken, Map.of("role", "ADMIN"));
        assertThat(activities("ROLE_CHANGED")).isEqualTo(1);
    }

    @Test
    void lastAdminCannotDemoteSelfOrLeave() throws Exception {
        newUser(family);
        Res demote = patch("/api/families/current/members/" + admin + "/role", adminToken, Map.of("role", "MEMBER"));
        assertThat(demote.status()).isEqualTo(409);
        assertThat(demote.code()).isEqualTo("FAMILY_LAST_ADMIN");

        Res leave = post("/api/families/current/leave", adminToken, null);
        assertThat(leave.status()).isEqualTo(409);
        assertThat(leave.code()).isEqualTo("FAMILY_LAST_ADMIN");
    }

    @Test
    void twoAdminsDemotingEachOtherConcurrently_keepAtLeastOneAdmin() throws Exception {
        UUID b = newAdmin(family);
        String bToken = tokenFor(b);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Integer>> futures = new ArrayList<>();
        Callable<Integer> aDemotesB = () -> {
            start.await();
            return patch("/api/families/current/members/" + b + "/role", adminToken, Map.of("role", "MEMBER")).status();
        };
        Callable<Integer> bDemotesA = () -> {
            start.await();
            return patch("/api/families/current/members/" + admin + "/role", bToken, Map.of("role", "MEMBER")).status();
        };
        futures.add(pool.submit(aDemotesB));
        futures.add(pool.submit(bDemotesA));
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get());
        }
        pool.shutdown();
        assertThat(statuses).contains(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE family_id = ? AND role = 'ADMIN'",
                Integer.class, family)).isEqualTo(1);
    }

    @Test
    void removedMemberLosesAccessImmediately_andNameStaysInHistory() throws Exception {
        UUID b = newUser(family);
        String bToken = tokenFor(b);
        UUID account = newAccount(family, "CASH", "Ví");
        // B tạo một giao dịch trước khi bị xóa.
        loginAs(b, family);
        TransactionRequest req = TxFactory.income(account, 100_000L, java.time.YearMonth.now().toString());
        UUID txId = transactions.save(req).getId();
        clearAuthentication();

        Res removed = delete("/api/families/current/members/" + b, adminToken);
        assertThat(removed.status()).isEqualTo(200);
        assertThat(activities("MEMBER_REMOVED")).isEqualTo(1);

        Res me = get("/api/auth/me", bToken);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("hasFamily").asBoolean()).isFalse();
        Res accounts = get("/api/accounts", bToken);
        assertThat(accounts.status()).isEqualTo(403);
        assertThat(accounts.code()).isEqualTo("FAMILY_REQUIRED");

        // FR-029: tên người tạo vẫn hiện trong lịch sử của gia đình.
        assertThat(jdbcUserNames(b)).containsEntry(b, username(b));
        assertThat(txId).isNotNull();
    }

    private Map<UUID, String> jdbcUserNames(UUID userId) {
        return userRepo.usernamesInFamily(family, List.of(userId));
    }

    @Autowired
    private com.familyfinance.repository.UserRepo userRepo;

    @Autowired
    private TransactionService transactions;

    private void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void removeSelfAndOutsider() throws Exception {
        Res self = delete("/api/families/current/members/" + admin, adminToken);
        assertThat(self.status()).isEqualTo(400);
        assertThat(self.code()).isEqualTo("FAMILY_CANNOT_REMOVE_SELF");

        UUID outsider = newUser(newFamily());
        Res other = delete("/api/families/current/members/" + outsider, adminToken);
        assertThat(other.status()).isEqualTo(404);
        assertThat(other.code()).isEqualTo("FAMILY_MEMBER_NOT_FOUND");
    }

    @Test
    void memberLeaves() throws Exception {
        UUID b = newUser(family);
        Res r = post("/api/families/current/leave", tokenFor(b), null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("familyDissolved").asBoolean()).isFalse();
        assertThat(activities("MEMBER_LEFT")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT family_id IS NULL FROM users WHERE id = ?", Boolean.class, b)).isTrue();
    }

    @Test
    void lastMemberOfEmptyFamilyDissolvesIt() throws Exception {
        Res r = post("/api/families/current/leave", adminToken, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("familyDissolved").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM families WHERE id = ?", Integer.class, family)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, admin)).isEqualTo(1);
        assertThat(get("/api/auth/me", adminToken).data().path("hasFamily").asBoolean()).isFalse();
    }

    @Test
    void lastMemberOfFamilyWithDataCannotLeave() throws Exception {
        newAccount(family, "CASH", "Ví");
        Res r = post("/api/families/current/leave", adminToken, null);
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("FAMILY_LAST_MEMBER_HAS_DATA");
        assertThat(jdbc.queryForObject("SELECT family_id FROM users WHERE id = ?", UUID.class, admin)).isEqualTo(family);
    }

    @Test
    void userWithoutFamilyLeaving_returnsFamilyRequired() throws Exception {
        Res r = post("/api/families/current/leave", tokenFor(newUserWithoutFamily()), null);
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo("FAMILY_REQUIRED");
    }

    @Test
    void activityFeedPagination_andFormerMemberFlag() throws Exception {
        UUID b = newUser(family);
        patch("/api/families/current", adminToken, Map.of("name", "Nhà Một"));
        patch("/api/families/current", adminToken, Map.of("name", "Nhà Hai"));
        delete("/api/families/current/members/" + b, adminToken);

        Res first = get("/api/families/current/activities?size=2", adminToken);
        assertThat(first.status()).isEqualTo(200);
        JsonNode items = first.data().path("items");
        assertThat(items).hasSize(2);
        assertThat(items.get(0).path("type").asText()).isEqualTo("MEMBER_REMOVED");
        assertThat(items.get(0).path("target").path("formerMember").asBoolean()).isTrue();
        assertThat(items.get(0).path("actor").has("formerMember")).isFalse();
        long next = first.data().path("nextBefore").asLong();
        assertThat(next).isPositive();

        Res second = get("/api/families/current/activities?size=2&before=" + next, adminToken);
        assertThat(second.data().path("items").get(0).path("type").asText()).isEqualTo("FAMILY_RENAMED");
        assertThat(second.data().path("items").get(0).path("details").path("to").asText()).isEqualTo("Nhà Một");
    }
}
