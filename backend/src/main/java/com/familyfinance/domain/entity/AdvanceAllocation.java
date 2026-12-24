package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 011: phân bổ do người dùng chọn — lần hoàn trả {@code repayTransactionId} trả {@code amount} cho một khoản
 * tạm ứng (giao dịch {@code itemTransactionId} hoặc bút toán OPENING {@code itemEntryId}).
 * Chỉ đọc; chỉ sp_record_advance_allocations ghi bảng này (data-model §2).
 */
@Entity
@Immutable
@Table(name = "advance_allocations")
@Getter
public class AdvanceAllocation {

    @Id
    private UUID id;

    private UUID familyId;

    private UUID advanceAccountId;

    private UUID repayTransactionId;

    private UUID itemTransactionId;

    private UUID itemEntryId;

    private Long amount;

    private Integer lineNo;

    private UUID createdBy;

    private OffsetDateTime createdAt;
}
