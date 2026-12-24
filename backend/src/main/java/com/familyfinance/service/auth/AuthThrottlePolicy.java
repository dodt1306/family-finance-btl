package com.familyfinance.service.auth;

import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.AuthThrottle;

import java.time.Duration;
import java.time.Instant;

/** 010 research R6: tính trạng thái bộ đếm chống dò. Lớp thuần, không truy cập DB. */
public final class AuthThrottlePolicy {

    /** Kết quả kiểm tra: có bị khóa không và còn bao nhiêu giây. */
    public record Decision(boolean locked, long retryAfterSeconds) {
        static final Decision OPEN = new Decision(false, 0);
    }

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private AuthThrottlePolicy() {
    }

    /** Đang khóa hay không tại thời điểm now. */
    public static Decision evaluate(AuthThrottle current, Instant now) {
        if (current == null || current.getLockedUntil() == null || !current.getLockedUntil().isAfter(now)) {
            return Decision.OPEN;
        }
        long seconds = Duration.between(now, current.getLockedUntil()).toSeconds();
        return new Decision(true, Math.max(1, seconds));
    }

    /**
     * Trạng thái sau một lần thất bại. Ngoài cửa sổ (hoặc vừa hết khóa) thì đếm lại từ 1;
     * đủ ngưỡng thì khóa trong rule.lock().
     */
    public static AuthThrottle next(AuthThrottle current, AuthProperties.Rule rule, String key, Instant now) {
        boolean fresh = current == null
                || !current.getWindowStartedAt().plus(rule.window()).isAfter(now)
                || (current.getLockedUntil() != null && !current.getLockedUntil().isAfter(now));
        int attempts = fresh ? 1 : current.getAttempts() + 1;
        Instant windowStart = fresh ? now : current.getWindowStartedAt();
        Instant lockedUntil = attempts >= rule.getMaxAttempts() ? now.plus(rule.lock()) : null;
        return new AuthThrottle(key, attempts, windowStart, lockedUntil, now);
    }
}
