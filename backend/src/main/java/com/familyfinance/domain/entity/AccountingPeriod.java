package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.PeriodStatus;
import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Kỳ tháng của một gia đình (OPEN / CLOSED) — chỉ đọc; chỉ stored procedure ghi. */
@Entity
@Immutable
@Table(name = "accounting_periods")
@IdClass(AccountingPeriod.Key.class)
@Getter
public class AccountingPeriod {

    @Id
    private UUID familyId;

    @Id
    private String month;

    @Enumerated(EnumType.STRING)
    private PeriodStatus status;

    private OffsetDateTime updatedAt;

    /** Khóa chính ghép: gia đình + tháng. */
    @Getter
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID familyId;
        private String month;
    }
}
