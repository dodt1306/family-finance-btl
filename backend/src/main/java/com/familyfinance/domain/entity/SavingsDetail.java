package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 007: thông tin sổ tiết kiệm (một dòng / tài khoản SAVINGS). Trigger DB chặn tài khoản khác loại. */
@Entity
@Table(name = "savings_details")
@Data
public class SavingsDetail {

    @Id
    private UUID accountId;
    private UUID familyId;
    private String depositNo;
    private String bank;
    private LocalDate depositDate;
    private Integer termMonths;
    private BigDecimal annualRate;

    @Version
    private Integer version;

    private OffsetDateTime updatedAt;
}
