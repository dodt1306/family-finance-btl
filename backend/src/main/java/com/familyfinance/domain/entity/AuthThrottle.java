package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** 010 data-model §7: bộ đếm chống dò (đăng nhập, mã mời, kiểm tra trùng). */
@Entity
@Table(name = "auth_throttle")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
public class AuthThrottle {

    @Id
    @Column(length = 160)
    private String key;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
