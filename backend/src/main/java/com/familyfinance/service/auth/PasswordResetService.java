package com.familyfinance.service.auth;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.PasswordResetToken;
import com.familyfinance.domain.entity.User;
import com.familyfinance.domain.enumtype.MailStatus;
import com.familyfinance.domain.enumtype.ResetTokenStatus;
import com.familyfinance.domain.enumtype.ResetTokenView;
import com.familyfinance.domain.enumtype.SessionRevokeReason;
import com.familyfinance.dto.auth.ResetTokenStatusDTO;
import com.familyfinance.repository.PasswordResetTokenRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.service.gmail.ReturnOriginPolicy;
import com.familyfinance.service.mail.MailService;
import com.familyfinance.service.mail.MailTemplates;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 010 research R11 (FR-035–FR-037): quên mật khẩu qua email.
 * <ul>
 *   <li>Phản hồi "forgot" giống hệt nhau dù email có tồn tại hay không; tra cứu + gửi thư chạy bất đồng bộ (SC-011).</li>
 *   <li>Token 32 byte, chỉ lưu SHA-256, dùng một lần, hạn 60 phút; yêu cầu mới thay thế liên kết cũ.</li>
 *   <li>Tối đa 3 thư / giờ / tài khoản; thư gửi lỗi không bị tính.</li>
 * </ul>
 */
@Slf4j
@Service
public class PasswordResetService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepo userRepo;
    private final PasswordResetTokenRepo tokenRepo;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final AuthThrottleService throttle;
    private final MailService mailService;
    private final ReturnOriginPolicy originPolicy;
    private final AuthProperties props;
    private final TaskExecutor executor;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** Nhận các thành phần phụ thuộc và nhóm luồng gửi thư. */
    public PasswordResetService(UserRepo userRepo, PasswordResetTokenRepo tokenRepo, PasswordEncoder passwordEncoder,
                                SessionService sessionService, AuthThrottleService throttle, MailService mailService,
                                ReturnOriginPolicy originPolicy, AuthProperties props,
                                @Qualifier("mailExecutor") TaskExecutor executor, PlatformTransactionManager txManager,
                                Clock clock) {
        this.userRepo = userRepo;
        this.tokenRepo = tokenRepo;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.throttle = throttle;
        this.mailService = mailService;
        this.originPolicy = originPolicy;
        this.props = props;
        this.executor = executor;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
    }

    /** Luôn trả ngay; mọi việc còn lại chạy trên mailExecutor. */
    public void forgot(String email, String appOrigin, String ip) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        executor.execute(() -> {
            try {
                process(normalized, appOrigin, ip);
            } catch (RuntimeException e) {
                log.error("Không xử lý được yêu cầu quên mật khẩu: {}", e.getClass().getSimpleName());
            }
        });
    }

    /**
     * Phần bất đồng bộ của forgot; public để test gọi đồng bộ. appOrigin do client gửi: chỉ dùng khi nằm trong
     * danh sách địa chỉ ứng dụng cho phép, ngược lại dùng địa chỉ mặc định (không để liên kết trỏ ra ngoài).
     */
    public void process(String normalizedEmail, String appOrigin, String ip) {
        String origin = originPolicy.resolveOrFallback(appOrigin);
        /** Thư đã soạn xong, sẵn sàng gửi. */
        record Prepared(UUID tokenId, String to, MailTemplates.Mail mail) {
        }
        Prepared p = tx.execute(status -> {
            Optional<User> found = userRepo.findByEmailLower(normalizedEmail);
            if (found.isEmpty()) {
                return null;
            }
            User user = found.get();
            Instant now = clock.instant();
            if (tokenRepo.countRecentCounted(user.getId(), now.minus(Duration.ofHours(1)))
                    >= props.getPasswordReset().getMaxPerHour()) {
                return null;
            }
            tokenRepo.supersedePending(user.getId());
            String token = newToken();
            PasswordResetToken t = new PasswordResetToken();
            t.setId(UUID.randomUUID());
            t.setUserId(user.getId());
            t.setTokenHash(AuthThrottleService.sha256Hex(token));
            t.setCreatedAt(now);
            t.setExpiresAt(now.plus(Duration.ofMinutes(props.getPasswordReset().getTtlMinutes())));
            t.setStatus(ResetTokenStatus.PENDING);
            t.setMailStatus(MailStatus.QUEUED);
            t.setRequestedIp(ip == null ? null : ip.substring(0, Math.min(64, ip.length())));
            tokenRepo.save(t);
            String link = origin + "/?reset=" + token;
            return new Prepared(t.getId(), user.getEmail(), MailTemplates.passwordReset(user.effectiveName(),
                    user.getUsername(), link, props.getPasswordReset().getTtlMinutes()));
        });
        if (p == null) {
            return;
        }
        boolean sent = mailService.sendNow(p.to(), p.mail());
        tx.executeWithoutResult(status -> tokenRepo.updateMailStatus(p.tokenId(),
                sent ? MailStatus.SENT : MailStatus.FAILED, sent ? null : "SEND_FAILED"));
    }

    /** contracts §B: trạng thái liên kết (để trang đặt lại hiện đúng lý do). */
    @Transactional(readOnly = true)
    public ResetTokenStatusDTO status(String token) {
        Optional<PasswordResetToken> found = find(token);
        if (found.isEmpty()) {
            return new ResetTokenStatusDTO(ResetTokenView.NOT_FOUND.name(), null);
        }
        ResetTokenView view = view(found.get(), clock.instant());
        String username = view == ResetTokenView.VALID
                ? userRepo.findById(found.get().getUserId()).map(User::getUsername).orElse(null) : null;
        return new ResetTokenStatusDTO(view.name(), username);
    }

    /** FR-037: đặt mật khẩu mới, thu hồi mọi phiên, gỡ tạm khóa, gửi thư báo. */
    @Transactional
    public Map<String, String> reset(String token, String newPassword) {
        PasswordResetToken t = find(token).orElseThrow(
                () -> new BusinessException("RESET_TOKEN_NOT_FOUND", "Liên kết không hợp lệ"));
        Instant now = clock.instant();
        ResetTokenView view = view(t, now);
        if (view != ResetTokenView.VALID) {
            throw invalid(view);
        }
        User user = userRepo.findById(t.getUserId()).orElseThrow(
                () -> new BusinessException("RESET_TOKEN_NOT_FOUND", "Liên kết không hợp lệ"));
        PasswordPolicy.require(newPassword, user.getUsername());
        if (tokenRepo.markUsed(t.getId(), now) != 1) {
            throw invalid(view(tokenRepo.findById(t.getId()).orElse(t), now));
        }
        tokenRepo.supersedePending(user.getId());
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(now);
        userRepo.save(user);
        sessionService.revokeAllExcept(user.getId(), null, SessionRevokeReason.PASSWORD_RESET);
        throttle.reset("login:user:" + user.getId());
        mailService.sendPasswordChanged(user);
        return Map.of("username", user.getUsername());
    }

    /** Tìm yêu cầu theo token người dùng gửi lên. */
    private Optional<PasswordResetToken> find(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return Optional.empty();
        }
        return tokenRepo.findByTokenHash(AuthThrottleService.sha256Hex(token.trim()));
    }

    /** Tình trạng của liên kết tại thời điểm hiện tại. */
    private static ResetTokenView view(PasswordResetToken t, Instant now) {
        return switch (t.getStatus()) {
            case USED -> ResetTokenView.USED;
            case SUPERSEDED -> ResetTokenView.SUPERSEDED;
            case PENDING -> t.getExpiresAt().isAfter(now) ? ResetTokenView.VALID : ResetTokenView.EXPIRED;
        };
    }

    /** Lỗi tương ứng với liên kết không dùng được. */
    private static BusinessException invalid(ResetTokenView view) {
        return switch (view) {
            case USED -> new BusinessException("RESET_TOKEN_USED", "Liên kết đã được dùng");
            case SUPERSEDED -> new BusinessException("RESET_TOKEN_SUPERSEDED", "Đã có liên kết mới hơn");
            case EXPIRED -> new BusinessException("RESET_TOKEN_EXPIRED", "Liên kết đã hết hạn");
            default -> new BusinessException("RESET_TOKEN_NOT_FOUND", "Liên kết không hợp lệ");
        };
    }

    /** Token ngẫu nhiên 32 byte, an toàn khi đặt trong địa chỉ. */
    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
