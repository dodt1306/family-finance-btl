package com.familyfinance.ledger;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T042 (US1): đăng ký, kiểm tra trùng, tạo gia đình (FR-001–FR-010). */
class RegistrationIT extends AuthWebSupport {

    private static String uniq() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private Map<String, Object> form(String username, String email, String password) {
        Map<String, Object> m = new HashMap<>();
        m.put("displayName", "Bố Thử");
        m.put("username", username);
        m.put("email", email);
        m.put("password", password);
        return m;
    }

    @Test
    void registerLogsInImmediately_andStoresLowercaseUsername() throws Exception {
        String u = "DoDo" + uniq();
        Res r = post("/api/auth/register", null, form(u, u + "@example.com", "abcd1234"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("user").path("hasFamily").asBoolean()).isFalse();
        assertThat(r.data().path("username").asText()).isEqualTo(u.toLowerCase());
        assertThat(r.data().path("displayName").asText()).isEqualTo("Bố Thử");

        String token = r.data().path("token").asText();
        Res me = get("/api/auth/me", token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("username").asText()).isEqualTo(u.toLowerCase());
    }

    @Test
    void duplicateUsernameOrEmailIgnoringCase() throws Exception {
        String u = "dup" + uniq();
        assertThat(post("/api/auth/register", null, form(u, u + "@example.com", "abcd1234")).status()).isEqualTo(200);

        Res sameName = post("/api/auth/register", null, form(u.toUpperCase(), "other" + u + "@example.com", "abcd1234"));
        assertThat(sameName.status()).isEqualTo(400);
        assertThat(sameName.code()).isEqualTo("AUTH_003");

        Res sameEmail = post("/api/auth/register", null, form("x" + u, (u + "@EXAMPLE.com").toUpperCase(), "abcd1234"));
        assertThat(sameEmail.status()).isEqualTo(400);
        assertThat(sameEmail.code()).isEqualTo("AUTH_EMAIL_TAKEN");
    }

    @Test
    void weakPasswordRejectedWithRules() throws Exception {
        String u = "weak" + uniq();
        Res r = post("/api/auth/register", null, form(u, u + "@example.com", "abcdefgh"));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("PASSWORD_TOO_WEAK");
        assertThat(r.data().path("rules").toString()).contains("NEEDS_DIGIT");
    }

    @Test
    void invalidFieldsReturnFieldErrors() throws Exception {
        Map<String, Object> f = form("a", "not-an-email", "abcd1234");
        Res r = post("/api/auth/register", null, f);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(r.data().path("fieldErrors").has("username")).isTrue();
        assertThat(r.data().path("fieldErrors").has("email")).isTrue();
    }

    @Test
    void familyIdIsRejected_andNoUserCreated() throws Exception {
        String u = "fam" + uniq();
        Map<String, Object> f = form(u, u + "@example.com", "abcd1234");
        f.put("familyId", DUMP_FAMILY.toString());
        Res r = post("/api/auth/register", null, f);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("FAMILY_JOIN_REQUIRES_INVITATION");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE username = ?", Integer.class, u)).isZero();
    }

    @Test
    void resubmitWithSameRequestId() throws Exception {
        String u = "req" + uniq();
        Map<String, Object> f = form(u, u + "@example.com", "abcd1234");
        f.put("requestId", UUID.randomUUID().toString());
        Res first = post("/api/auth/register", null, f);
        Res second = post("/api/auth/register", null, f);
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.data().path("id").asText()).isEqualTo(first.data().path("id").asText());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE username = ?", Integer.class, u)).isEqualTo(1);

        f.put("password", "khac12345");
        Res wrong = post("/api/auth/register", null, f);
        assertThat(wrong.code()).isEqualTo("AUTH_003");
    }

    @Test
    void availability() throws Exception {
        loadDumpOnce();
        Res r = get("/api/auth/availability?username=ADMIN&email=bad", null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.data().path("usernameAvailable").asBoolean()).isFalse();
        assertThat(r.data().has("emailAvailable")).isFalse();

        Res free = get("/api/auth/availability?username=free" + uniq(), null);
        assertThat(free.data().path("usernameAvailable").asBoolean()).isTrue();
    }

    @Test
    void availabilityIsRateLimitedPerIp() throws Exception {
        jdbc.update("DELETE FROM auth_throttle WHERE key LIKE 'avail:ip:%'");
        int last = 0;
        for (int i = 0; i < 31; i++) {
            last = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .get("/api/auth/availability?username=abc" + i), null, null).status();
        }
        assertThat(last).isEqualTo(429);
        jdbc.update("DELETE FROM auth_throttle WHERE key LIKE 'avail:ip:%'");
    }

    @Test
    void createFamily_makesCreatorAdmin_andIsIdempotent() throws Exception {
        String u = "fa" + uniq();
        String token = post("/api/auth/register", null, form(u, u + "@example.com", "abcd1234"))
                .data().path("token").asText();
        String requestId = UUID.randomUUID().toString();

        Res created = post("/api/families", token, Map.of("name", "  Nhà Thử  ", "requestId", requestId));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.data().path("name").asText()).isEqualTo("Nhà Thử");
        assertThat(created.data().path("myRole").asText()).isEqualTo("ADMIN");
        String familyId = created.data().path("id").asText();

        Res me = get("/api/auth/me", token);
        assertThat(me.data().path("familyName").asText()).isEqualTo("Nhà Thử");
        assertThat(me.data().path("role").asText()).isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM family_activities WHERE family_id = ?::uuid "
                + "AND type = 'FAMILY_CREATED'", Integer.class, familyId)).isEqualTo(1);

        Res again = post("/api/families", token, Map.of("name", "Nhà Thử", "requestId", requestId));
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.data().path("id").asText()).isEqualTo(familyId);

        Res other = post("/api/families", token, Map.of("name", "Nhà Khác", "requestId", UUID.randomUUID().toString()));
        assertThat(other.status()).isEqualTo(409);
        assertThat(other.code()).isEqualTo("FAMILY_ALREADY_MEMBER");

        // Gia đình mới: các trang chính trả danh sách rỗng, không lỗi (FR-008).
        for (String url : List.of("/api/accounts", "/api/funds", "/api/liabilities", "/api/recurring-items",
                "/api/orders")) {
            Res page = get(url, token);
            assertThat(page.status()).as(url).isEqualTo(200);
        }
    }

    @Test
    void createFamilyNameTooShort() throws Exception {
        String u = "sh" + uniq();
        String token = post("/api/auth/register", null, form(u, u + "@example.com", "abcd1234"))
                .data().path("token").asText();
        Res r = post("/api/families", token, Map.of("name", "A"));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
    }
}
