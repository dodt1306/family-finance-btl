package com.familyfinance.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * 010 research R1: JWT chỉ mang người dùng (sub) và phiên (sid). Gia đình / vai trò luôn đọc từ DB mỗi request,
 * nên đổi vai trò hay bị xóa khỏi gia đình có hiệu lực ngay. Hạn token = hạn phiên (user_sessions.expires_at).
 */
@Component
public class JwtUtil {

    public static final String CLAIM_SESSION = "sid";

    /** Token phát trước 010 (không có sid): coi như hết hạn, người dùng đăng nhập lại một lần. */
    public static class LegacyTokenException extends JwtException {
        public LegacyTokenException() {
            super("Token không gắn phiên");
        }
    }

    /** Nội dung cần dùng của token: người dùng và phiên. */
    public record Parsed(UUID userId, UUID sessionId) {
    }

    @Value("${jwt.secret}")
    private String jwtSecret;

    /** Khóa ký HMAC giải mã từ cấu hình jwt.secret (Base64). */
    private SecretKey getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /** Tạo token đã ký, gắn mã phiên để có thể thu hồi. */
    public String generate(UUID userId, UUID sessionId, Instant issuedAt, Instant expiresAt) {
        return Jwts.builder()
                .subject(userId.toString())
                .claim(CLAIM_SESSION, sessionId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(getSigningKey())
                .compact();
    }

    /** Ném JwtException khi chữ ký sai / hết hạn / sai định dạng; LegacyTokenException khi thiếu sid. */
    public Parsed parse(String token) {
        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (IllegalArgumentException e) {
            throw new JwtException("Token rỗng hoặc sai định dạng", e);
        }
        String sid = claims.get(CLAIM_SESSION, String.class);
        if (sid == null || claims.getSubject() == null) {
            throw new LegacyTokenException();
        }
        try {
            return new Parsed(UUID.fromString(claims.getSubject()), UUID.fromString(sid));
        } catch (IllegalArgumentException e) {
            // Token cũ có sub = username: không phải UUID.
            throw new LegacyTokenException();
        }
    }
}
