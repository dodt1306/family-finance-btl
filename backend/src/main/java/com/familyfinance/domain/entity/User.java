package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Tài khoản người dùng. 010 data-model §1: có thể chưa thuộc gia đình nào (family, role = null);
 * tên đăng nhập lưu chữ thường với tài khoản mới, duy nhất không phân biệt hoa thường.
 */
@Entity
@Table(name = "users")
@Data
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private String password;

    private String email;

    @Column(name = "display_name", length = 60)
    private String displayName;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "family_id")
    private Family family;

    /** ADMIN / MEMBER; null khi chưa có gia đình (ck_users_family_role). */
    private String role;

    @Column(name = "family_joined_at")
    private Instant familyJoinedAt;

    @Column(name = "registration_request_id")
    private UUID registrationRequestId;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /** Tên hiển thị hiệu dụng: display_name nếu có, ngược lại username. */
    public String effectiveName() {
        return displayName != null && !displayName.isBlank() ? displayName : username;
    }
}
