package com.familyfinance.ledger;

import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * 009 T095: giá trị giả cho các bí mật mà application.yml chỉ đọc từ biến môi trường (DB_PASSWORD, JWT_SECRET,
 * GEMINI_API_KEY). Test không gọi Gemini / Google thật nên giá trị chỉ cần đúng định dạng.
 */
public final class TestSecrets {

    /** Base64 của 48 byte ASCII, đủ cho HMAC-SHA. Chỉ dùng trong test. */
    public static final String JWT_SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQta2V5LWZvci1pbnRlZ3JhdGlvbi10ZXN0cw==";

    private TestSecrets() {
    }

    public static void register(DynamicPropertyRegistry r) {
        r.add("jwt.secret", () -> JWT_SECRET);
        r.add("google.ai.api-key", () -> "test-gemini-key");
        // 010: thư chỉ ghi log (test thay MailGateway khi cần), scheduler bảo trì không tự chạy.
        r.add("app.mail.mode", () -> "log");
        r.add("app.auth.scheduler-enabled", () -> "false");
    }
}
