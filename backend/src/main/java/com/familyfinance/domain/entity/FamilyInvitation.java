package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.InvitationStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** 010 data-model §4: lời mời vào gia đình, dùng một lần, hạn 7 ngày. Thuộc gia đình, không thuộc người tạo. */
@Entity
@Table(name = "family_invitations")
@Getter @Setter
@NoArgsConstructor
public class FamilyInvitation {

    @Id
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(nullable = false, length = 8, columnDefinition = "char(8)")
    private String code;

    /** ADMIN / MEMBER */
    @Column(nullable = false)
    private String role;

    @Column(length = 60)
    private String note;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvitationStatus status = InvitationStatus.PENDING;

    @Column(name = "used_by")
    private UUID usedBy;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "request_id")
    private UUID requestId;

    /** Trạng thái hiệu lực tại now: PENDING đã quá hạn được coi là EXPIRED (data-model §4). */
    public InvitationStatus effectiveStatus(Instant now) {
        return status == InvitationStatus.PENDING && !expiresAt.isAfter(now) ? InvitationStatus.EXPIRED : status;
    }
}
