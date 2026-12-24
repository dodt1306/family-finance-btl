package com.familyfinance.ledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * 010: nền cho test đi qua tầng security bằng HTTP (MockMvc). Gọi API như frontend: JSON + Bearer token.
 */
@AutoConfigureMockMvc
public abstract class AuthWebSupport extends AbstractLedgerIT {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    /** Phản hồi HTTP đã đọc: status + body JSON. */
    public record Res(int status, JsonNode body) {
        public String code() {
            return body.path("code").asText(null);
        }

        public JsonNode data() {
            return body.path("data");
        }
    }

    protected Res call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        MockHttpServletResponse r = mvc.perform(req.with(rq -> {
            rq.setRemoteAddr("10.0.0." + (Math.abs(Thread.currentThread().getName().hashCode()) % 200 + 1));
            return rq;
        })).andReturn().getResponse();
        r.setCharacterEncoding("UTF-8");
        String text = r.getContentAsString();
        return new Res(r.getStatus(), text.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(text));
    }

    protected Res get(String url, String token) throws Exception {
        return call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url), token, null);
    }

    protected Res post(String url, String token, Object body) throws Exception {
        return call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url), token, body);
    }

    protected Res patch(String url, String token, Object body) throws Exception {
        return call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(url), token, body);
    }

    protected Res delete(String url, String token) throws Exception {
        return call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(url), token, null);
    }

    /** Đặt mật khẩu đã biết cho một user (qua JDBC) để đăng nhập bằng HTTP. */
    protected void setPassword(UUID userId, String raw) {
        jdbc.update("UPDATE users SET password = ? WHERE id = ?", passwordEncoder.encode(raw), userId);
    }

    protected String username(UUID userId) {
        return jdbc.queryForObject("SELECT username FROM users WHERE id = ?", String.class, userId);
    }

    /** Đăng nhập bằng HTTP, trả token. */
    protected String login(String usernameOrEmail, String password, boolean remember) throws Exception {
        Res r = post("/api/auth/login", null,
                Map.of("username", usernameOrEmail, "password", password, "rememberMe", remember));
        if (r.status() != 200) {
            throw new AssertionError("Đăng nhập thất bại: " + r.status() + " " + r.body());
        }
        return r.data().path("token").asText();
    }

    /** Đặt mật khẩu "matkhau2026" rồi đăng nhập user, trả token. */
    protected String tokenFor(UUID userId) throws Exception {
        setPassword(userId, "matkhau2026");
        return login(username(userId), "matkhau2026", false);
    }
}
