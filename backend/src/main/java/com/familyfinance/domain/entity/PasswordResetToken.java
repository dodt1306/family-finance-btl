package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.MailStatus;
import com.familyfinance.domain.enumtype.ResetTokenStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** 010 data-model §6: yêu cầu đặt lại mật khẩu. Chỉ lưu SHA-256 của token (research R11). */
@Entity
@Table(name = "password_reset_tokens")
@Getter @Setter
@NoArgsConstructor
public class PasswordResetToken {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "token_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ResetTokenStatus status = ResetTokenStatus.PENDING;

    @Column(name = "used_at")
    private Instant usedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "mail_status", nullable = false)
    private MailStatus mailStatus = MailStatus.QUEUED;

    @Column(name = "mail_error", length = 255)
    private String mailError;

    @Column(name = "requested_ip", length = 64)
    private String requestedIp;
}
