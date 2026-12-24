package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.GmailLinkStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Liên kết Gmail của một gia đình (009 data-model §1).
 * <p><b>KHÔNG trả entity này ra controller (FR-015)</b>: accessToken / refreshToken không bao giờ rời server;
 * luôn đi qua GmailMapper → GmailLinkDTO.
 */
@Entity
@Table(name = "gmail_account")
@DynamicUpdate
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
public class GmailAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private UUID familyId;

    /** Địa chỉ Gmail, chữ thường. Liên kết cũ có thể null tới lượt đồng bộ kế tiếp. */
    private String email;

    @Column(columnDefinition = "TEXT")
    private String accessToken;

    @Column(columnDefinition = "TEXT")
    private String refreshToken;

    /** Hạn access token (cột timestamp không múi giờ, giữ từ trước 009). */
    private Instant expiry;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createdAt;

    /* ---------- 009 ---------- */
    private String label;
    private UUID linkedByUserId;
    private Instant linkedAt;
    private String grantedScopes;
    /** Số lần liên kết lại / kết nối lại sau lần liên kết đầu; > 0 thì giao diện ghi "Kết nối lại bởi …". */
    private int relinkCount;

    @Enumerated(EnumType.STRING)
    private GmailLinkStatus status = GmailLinkStatus.ACTIVE;

    private boolean paused;
    private Instant lastListedAt;
    private Instant lastSyncStartedAt;
    private Instant lastSyncFinishedAt;
    private String lastSyncStatus;
    private Instant lastSuccessAt;
    private Instant nextSyncAt;
    private int consecutiveFailures;
    private String lastErrorCode;
    private Instant lastErrorAt;

    /** Lease (research R5): lượt đang giữ liên kết; chỉ ghi bằng câu UPDATE có điều kiện trong GmailAccountRepo. */
    @Column(insertable = false, updatable = false)
    private UUID currentRunId;

    @Column(insertable = false, updatable = false)
    private Instant leaseUntil;

    private Instant updatedAt;

    /** Cập nhật thời điểm sửa trước khi lưu. */
    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
