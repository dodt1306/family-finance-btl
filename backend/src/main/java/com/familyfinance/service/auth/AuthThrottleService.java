package com.familyfinance.service.auth;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.AuthThrottle;
import com.familyfinance.repository.AuthThrottleRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

/**
 * 010 research R6: chống dò mật khẩu (FR-013), mã mời (FR-024) và kiểm tra trùng.
 * Ghi bằng REQUIRES_NEW để bộ đếm không bị rollback cùng giao dịch nghiệp vụ đang lỗi.
 */
@Service
@RequiredArgsConstructor
public class AuthThrottleService {

    private final AuthThrottleRepo repo;
    private final AuthProperties props;
    private final Clock clock;

    /** Luật cho đăng nhập. */
    public AuthProperties.Rule loginRule() {
        return props.getThrottle().getLogin();
    }

    /** Luật cho nhập mã mời. */
    public AuthProperties.Rule inviteRule() {
        return props.getThrottle().getInvite();
    }

    /** Luật cho kiểm tra tên / email. */
    public AuthProperties.Rule availabilityRule() {
        return props.getThrottle().getAvailability();
    }

    /** Ném lỗi khóa nếu khóa đang bị khóa. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void check(String key) {
        AuthThrottlePolicy.Decision d = AuthThrottlePolicy.evaluate(repo.findByKey(key).orElse(null), clock.instant());
        if (d.locked()) {
            throw locked(key, d.retryAfterSeconds());
        }
    }

    /** Ghi một lần thất bại; trả quyết định sau khi ghi (locked = lần này làm khóa). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AuthThrottlePolicy.Decision recordFailure(String key, AuthProperties.Rule rule) {
        Instant now = clock.instant();
        AuthThrottle next = AuthThrottlePolicy.next(repo.findByKey(key).orElse(null), rule, key, now);
        repo.upsert(key, next.getAttempts(), next.getWindowStartedAt(), next.getLockedUntil(), now);
        return AuthThrottlePolicy.evaluate(next, now);
    }

    /** Xóa bộ đếm sau khi thành công. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reset(String key) {
        repo.deleteByKey(key);
    }

    /** Lỗi khóa tương ứng tiền tố khóa, kèm data.retryAfterSeconds. */
    public static BusinessException locked(String key, long retryAfterSeconds) {
        long minutes = Math.max(1, (retryAfterSeconds + 59) / 60);
        Map<String, Object> details = Map.of("retryAfterSeconds", retryAfterSeconds);
        if (key.startsWith("login:")) {
            return new BusinessException("AUTH_LOCKED",
                    "Tạm khóa đăng nhập, thử lại sau " + minutes + " phút", details);
        }
        if (key.startsWith("invite:")) {
            return new BusinessException("INVITATION_ATTEMPTS_LOCKED",
                    "Nhập sai mã quá nhiều lần, thử lại sau " + minutes + " phút", details);
        }
        return new BusinessException("AUTH_RATE_LIMITED", "Thao tác quá nhanh, thử lại sau ít phút", details);
    }

    /** Khóa không lưu chuỗi người dùng nhập ở dạng rõ (email…). */
    public static String hashed(String prefix, String raw) {
        String normalized = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return prefix + sha256Hex(normalized);
    }

    /** Băm SHA-256 dạng hex, để không lưu giá trị gốc. */
    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
