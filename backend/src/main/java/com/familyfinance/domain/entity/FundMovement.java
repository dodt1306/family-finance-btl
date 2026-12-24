package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.Immutable;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 007: một dòng phân bổ giữa các quỹ cùng tài khoản (chỉ ghi thêm). from / to null = phần chưa phân bổ.
 * Chỉ đọc qua JPA; ghi qua sp_record_fund_movements / sp_reverse_fund_batch trong FundService.
 */
@Entity
@Table(name = "fund_movements")
@Immutable
@Data
public class FundMovement {

    @Id
    private UUID id;
    private UUID familyId;
    private UUID accountId;
    private UUID batchId;
    private UUID fromFundId;
    private UUID toFundId;
    private Long amount;
    private LocalDate date;
    private String closingMonth;
    private UUID reversesMovementId;
    private String note;
    private String idempotencyKey;
    private UUID createdBy;
    private OffsetDateTime createdAt;
}
