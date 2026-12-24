package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.SessionRevokeReason;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** 010 data-model §3: một lần đăng nhập trên một thiết bị. JWT mang id phiên (claim sid). */
@Entity
@Table(name = "user_sessions")
@Getter @Setter
@NoArgsConstructor
public class UserSession {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "remember_me", nullable = false)
    private boolean rememberMe;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoke_reason")
    private SessionRevokeReason revokeReason;

    @Column(name = "user_agent", length = 255)
    private String userAgent;
}
