package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/** Cấu hình tự gắn đơn hàng từ Gmail vào một khoản nợ (bảng auto_configs). */
@Entity
@Table(
        name = "auto_configs",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_auto_configs_family_type", columnNames = {"family_id", "type"})
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AutoConfig {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "liability_id", nullable = false)
    private UUID liabilityId;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** Trước khi thêm mới: đặt thời điểm tạo và các giá trị mặc định. */
    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.enabled == null) {
            this.enabled = true;
        }
        if (this.type == null || this.type.isBlank()) {
            this.type = "DEFAULT";
        }
    }

    /** Trước khi cập nhật: đặt lại thời điểm sửa. */
    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
        if (this.type == null || this.type.isBlank()) {
            this.type = "DEFAULT";
        }
    }
}