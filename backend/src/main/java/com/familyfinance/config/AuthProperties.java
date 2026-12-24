package com.familyfinance.config;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 010: tham số phiên đăng nhập, chống dò, lời mời, đặt lại mật khẩu (research R1, R6, R8, R11). */
@ConfigurationProperties(prefix = "app.auth")
@Data
public class AuthProperties {

    /** Tắt trong test: AuthMaintenanceScheduler không tự chạy. */
    private boolean schedulerEnabled = true;
    private Session session = new Session();
    private Throttle throttle = new Throttle();
    private Invitation invitation = new Invitation();
    private PasswordReset passwordReset = new PasswordReset();

    /** Thời hạn phiên đăng nhập (app.auth.session). */
    @Data
    public static class Session {
        /** Hạn phiên có "Ghi nhớ đăng nhập" (FR-014). */
        private int rememberDays = 30;
        /** Hạn phiên không ghi nhớ. */
        private int defaultHours = 24;
        /** Cập nhật last_seen_at tối đa một lần mỗi N phút. */
        private int touchMinutes = 5;
    }

    /** Ngưỡng chống dò cho đăng nhập, mã mời và kiểm tra tên / email (app.auth.throttle). */
    @Data
    public static class Throttle {
        private Rule login = new Rule(5, 15, 15);
        private Rule invite = new Rule(10, 15, 15);
        private Rule availability = new Rule(30, 5, 5);
    }

    /** Một luật chống dò: số lần sai tối đa, cửa sổ đếm và thời gian khóa. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Rule {
        private int maxAttempts;
        private int windowMinutes;
        private int lockMinutes;

        public Duration window() {
            return Duration.ofMinutes(windowMinutes);
        }

        public Duration lock() {
            return Duration.ofMinutes(lockMinutes);
        }
    }

    /** Thời hạn và số lời mời đang chờ tối đa (app.auth.invitation). */
    @Data
    public static class Invitation {
        private int ttlDays = 7;
        private int maxPending = 20;
    }

    /** Thời hạn liên kết đặt lại mật khẩu và số yêu cầu tối đa mỗi giờ (app.auth.password-reset). */
    @Data
    public static class PasswordReset {
        private int ttlMinutes = 60;
        private int maxPerHour = 3;
    }
}
