package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.GmailMessageStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.util.UUID;

/**
 * Trạng thái một email đơn hàng hệ thống đã gặp (009 data-model §6) — căn cứ chống tạo đơn trùng. Không bị xóa khi
 * hủy liên kết (link_id → NULL), nên liên kết lại cùng hộp thư không nhập lại.
 */
@Entity
@Table(name = "gmail_messages")
@DynamicUpdate
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GmailMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private UUID familyId;

    @Column(updatable = false)
    private String mailboxEmail;

    @Column(updatable = false)
    private String messageId;

    /** Chỉ ghi bằng câu lệnh riêng (insertPending, relink); DB tự đặt NULL khi hủy liên kết. */
    @Column(updatable = false)
    private Long linkId;

    @Enumerated(EnumType.STRING)
    private GmailMessageStatus status;

    /** Số lần TỰ ĐỘNG xử lý mà thất bại, tính cả lần đầu (không tính AI_RATE_LIMITED, không tính "Thử lại"). */
    private int attempts;

    private String reasonCode;
    private String subject;
    private Instant receivedAt;
    private Integer orderId;

    @Column(insertable = false, updatable = false)
    private Instant firstSeenAt;

    private Instant lastAttemptAt;
    private UUID resolvedByUserId;
    private Instant resolvedAt;
    private Instant updatedAt;

    /** Cập nhật thời điểm sửa trước khi lưu. */
    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
