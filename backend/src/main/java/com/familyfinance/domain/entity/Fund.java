package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.FundType;
import jakarta.persistence.*;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Quỹ để dành nằm trong một tài khoản (bảng funds). */
@Entity
@Table(name = "funds")
@Data
public class Fund {

    @Id
    @GeneratedValue
    private UUID id;

    private UUID familyId;

    private UUID accountId;

    private UUID liabilityId;

    private String name;

    @Enumerated(EnumType.STRING)
    private FundType type; // GENERAL | YEARLY | DEBT | PARENTS

    private Boolean locked;

    /** 007: mục tiêu (tùy chọn, > 0). */
    private Long targetAmount;

    private String note;

    /** 007: thời điểm đóng; null = đang mở. */
    private OffsetDateTime closedAt;

    /** 007: khóa lạc quan khi sửa / khóa / đóng (spec FR-008). */
    @Version
    private Integer version;
}
