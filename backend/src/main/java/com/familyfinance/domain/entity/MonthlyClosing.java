package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.ClosingStatus;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Bản chốt tháng — chỉ đọc từ Java. Chỉ sp_close_month chèn và sp_reopen_month chuyển sang
 * SUPERSEDED; trigger trong DB chặn mọi sửa/xóa khác.
 */
@Entity
@Immutable
@Table(name = "monthly_closing")
@Getter
public class MonthlyClosing {

    @Id
    private UUID id;

    private UUID familyId;

    private String month; // YYYY-MM

    private Boolean closed;

    /** = result (có dấu): phần chuyển sang tháng sau. */
    private Long carryOverToNext;

    @Enumerated(EnumType.STRING)
    private ClosingStatus status;

    private Long carryIn;

    private Long totalIncome;

    private Long totalExpense;

    private Long totalAllocation;

    private Long totalWithdrawal;

    private Long adjustmentNet;

    private Long result;

    private UUID closedBy;

    private OffsetDateTime closedAt;

    private UUID supersededBy;

    private OffsetDateTime supersededAt;

    private String supersededReason;
}
