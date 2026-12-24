package com.familyfinance.service.auth;

import com.familyfinance.common.BusinessException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 010 research R5 (FR-003): quy tắc cho mọi mật khẩu mới (đăng ký, đổi, đặt lại).
 * Mật khẩu cũ của tài khoản có sẵn vẫn đăng nhập được, quy tắc chỉ áp khi đặt mật khẩu mới.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;
    /** BCrypt chỉ dùng 72 byte đầu. */
    public static final int MAX_BYTES = 72;

    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Pattern DIGIT = Pattern.compile("\\p{Nd}");

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private PasswordPolicy() {
    }

    /** Danh sách mã quy tắc chưa đạt: MIN_LENGTH, MAX_LENGTH, NEEDS_LETTER, NEEDS_DIGIT, SAME_AS_USERNAME. */
    public static List<String> violations(String password, String username) {
        List<String> rules = new ArrayList<>();
        String p = password == null ? "" : password;
        int length = p.codePointCount(0, p.length());
        if (length < MIN_LENGTH) {
            rules.add("MIN_LENGTH");
        }
        if (length > MAX_LENGTH || p.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            rules.add("MAX_LENGTH");
        }
        if (!LETTER.matcher(p).find()) {
            rules.add("NEEDS_LETTER");
        }
        if (!DIGIT.matcher(p).find()) {
            rules.add("NEEDS_DIGIT");
        }
        if (username != null && !username.isBlank() && p.equalsIgnoreCase(username.trim())) {
            rules.add("SAME_AS_USERNAME");
        }
        return rules;
    }

    /** Báo lỗi kèm các quy tắc chưa đạt nếu mật khẩu yếu. */
    public static void require(String password, String username) {
        List<String> rules = violations(password, username);
        if (!rules.isEmpty()) {
            throw new BusinessException("PASSWORD_TOO_WEAK", "Mật khẩu chưa đủ mạnh", Map.of("rules", rules));
        }
    }
}
