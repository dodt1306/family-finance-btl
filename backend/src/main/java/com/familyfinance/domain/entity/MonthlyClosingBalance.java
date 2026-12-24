package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.io.Serializable;
import java.util.UUID;

/** Số dư một tài khoản trong một bản chốt — bất biến; chỉ sp_close_month chèn. */
@Entity
@Immutable
@Table(name = "monthly_closing_balances")
@IdClass(MonthlyClosingBalance.Key.class)
@Getter
public class MonthlyClosingBalance {

    @Id
    private UUID closingId;

    @Id
    private UUID accountId;

    private Long openingBalance;

    private Long totalIncrease;

    private Long totalDecrease;

    private Long closingBalance;

    /** Khóa chính ghép: bản chốt + tài khoản. */
    @Getter
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID closingId;
        private UUID accountId;
    }
}
