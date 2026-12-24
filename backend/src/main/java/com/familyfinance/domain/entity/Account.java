package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.AccountType;
import jakarta.persistence.*;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Tài khoản tiền của gia đình (bảng accounts). balance là bản lưu tạm; số dư thật tính từ sổ cái. */
@Entity
@Table(name = "accounts")
@Data
public class Account {

    @Id
    @GeneratedValue
    private UUID id;

    private UUID familyId;

    private String name;

    @Enumerated(EnumType.STRING)
    private AccountType type; // CASH | SAVINGS | FUND

    /**
     * Cache của tổng sổ cái (FR-008): chỉ stored procedure cập nhật. JPA không bao giờ ghi đè
     * cột này khi cập nhật; DB còn chặn thêm bằng trigger tg_accounts_balance_guard.
     */
    @Column(updatable = false)
    private Long balance;

    /** 007: ghi chú tự do. */
    private String note;

    /** 007: thời điểm đóng; null = đang mở. Tài khoản đóng bị trigger chặn mọi bút toán mới. */
    private OffsetDateTime closedAt;

    /** 007: khóa lạc quan khi sửa / đóng / mở lại (spec FR-008). */
    @Version
    private Integer version;
}
