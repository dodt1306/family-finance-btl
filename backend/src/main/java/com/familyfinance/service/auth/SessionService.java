package com.familyfinance.service.auth;

import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.User;
import com.familyfinance.domain.entity.UserSession;
import com.familyfinance.domain.enumtype.SessionRevokeReason;
import com.familyfinance.repository.UserSessionRepo;
import com.familyfinance.security.JwtUtil;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * 010 research R1: phiên đăng nhập thu hồi được. Mỗi JWT gắn một hàng user_sessions (claim sid);
 * filter xác thực phiên + nạp người dùng trong một truy vấn.
 */
@Service
@RequiredArgsConstructor
public class SessionService {

    public static final String SESSION_EXPIRED = "AUTH_SESSION_EXPIRED";
    public static final String SESSION_REVOKED = "AUTH_SESSION_REVOKED";

    private final UserSessionRepo repo;
    private final JwtUtil jwtUtil;
    private final AuthProperties props;
    private final Clock clock;

    /** Phiên vừa cấp: mã, token và thời hạn. */
    public record Issued(UUID sessionId, String token, Instant expiresAt, long expiresInSeconds) {
    }

    /** Kết quả xác thực token: user + sessionId khi hợp lệ, ngược lại errorCode. */
    public record AuthResult(User user, UUID sessionId, String errorCode) {
        public boolean ok() {
            return errorCode == null;
        }

        static AuthResult error(String code) {
            return new AuthResult(null, null, code);
        }
    }

    /** Tạo phiên trong CSDL và token tương ứng; thời hạn theo lựa chọn ghi nhớ. */
    @Transactional
    public Issued create(User user, boolean rememberMe, String userAgent) {
        Instant now = clock.instant();
        AuthProperties.Session cfg = props.getSession();
        Duration ttl = rememberMe ? Duration.ofDays(cfg.getRememberDays()) : Duration.ofHours(cfg.getDefaultHours());
        UserSession s = new UserSession();
        s.setId(UUID.randomUUID());
        s.setUser(user);
        s.setRememberMe(rememberMe);
        s.setExpiresAt(now.plus(ttl));
        s.setLastSeenAt(now);
        s.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(255, userAgent.length())));
        repo.save(s);
        String token = jwtUtil.generate(user.getId(), s.getId(), now, s.getExpiresAt());
        return new Issued(s.getId(), token, s.getExpiresAt(), ttl.toSeconds());
    }

    /** Kiểm tra token và phiên còn hiệu lực. */
    @Transactional
    public AuthResult authenticate(String token) {
        JwtUtil.Parsed parsed;
        try {
            parsed = jwtUtil.parse(token);
        } catch (JwtException e) {
            return AuthResult.error(SESSION_EXPIRED);
        }
        Optional<UserSession> found = repo.findWithUser(parsed.sessionId());
        if (found.isEmpty()) {
            return AuthResult.error(SESSION_EXPIRED);
        }
        UserSession s = found.get();
        Instant now = clock.instant();
        if (s.getRevokedAt() != null) {
            return AuthResult.error(SESSION_REVOKED);
        }
        if (!s.getExpiresAt().isAfter(now) || !s.getUser().getId().equals(parsed.userId())) {
            return AuthResult.error(SESSION_EXPIRED);
        }
        Duration touch = Duration.ofMinutes(props.getSession().getTouchMinutes());
        repo.touch(s.getId(), now, now.minus(touch));
        return new AuthResult(s.getUser(), s.getId(), null);
    }

    /** Thu hồi một phiên. */
    @Transactional
    public void revoke(UUID sessionId, SessionRevokeReason reason) {
        if (sessionId != null) {
            repo.revoke(sessionId, clock.instant(), reason);
        }
    }

    /** Thu hồi mọi phiên còn hiệu lực của người dùng, trừ keep (null = tất cả). */
    @Transactional
    public int revokeAllExcept(UUID userId, UUID keep, SessionRevokeReason reason) {
        return repo.revokeAllExcept(userId, keep, clock.instant(), reason);
    }
}
