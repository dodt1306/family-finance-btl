package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.LiabilityMovementKind;
import com.familyfinance.domain.enumtype.MovementSource;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Biến động số gốc khoản nợ — chỉ đọc từ Java; chỉ sp_record_liability_movement được chèn. */
@Entity
@Immutable
@Table(name = "liability_movements")
@Getter
public class LiabilityMovement {

    @Id
    private UUID id;

    private UUID familyId;

    private UUID liabilityId;

    @Enumerated(EnumType.STRING)
    private LiabilityMovementKind kind;

    private Long amount;

    private String effectiveMonth;

    private Integer orderId;

    private UUID reversesMovementId;

    @Enumerated(EnumType.STRING)
    private MovementSource source;

    private String note;

    private UUID createdBy;

    private OffsetDateTime createdAt;
}
