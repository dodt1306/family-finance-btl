package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.OAuthPurpose;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Phiên liên kết Google đang chờ quay về (009 data-model §2, research R1, R2a). Dùng một lần. */
@Entity
@Table(name = "gmail_oauth_states")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GmailOAuthState {

    @Id
    private String state;

    private UUID familyId;
    private UUID userId;

    @Enumerated(EnumType.STRING)
    private OAuthPurpose purpose;

    /** Bắt buộc khi RECONNECT. */
    private Long linkId;

    private String codeVerifier;

    /** Địa chỉ ứng dụng nơi người dùng bắt đầu, đã chuẩn hóa và nằm trong danh sách cho phép. */
    private String returnOrigin;

    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    private Instant expiresAt;

    @Column(insertable = false, updatable = false)
    private Instant usedAt;
}
