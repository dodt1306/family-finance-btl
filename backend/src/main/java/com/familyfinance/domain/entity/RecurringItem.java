package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.domain.enumtype.TransactionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Khoản thu chi lặp lại hằng tháng (bảng recurring_items). */
@Entity
@Table(name = "recurring_items")
@Getter
@Setter
public class RecurringItem {

    @Id
    private UUID id;

    private UUID familyId;

    private String name;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    private OwnerType ownerType;

    // 🔑 QUAN TRỌNG
    private UUID accountFrom;   // nullable
    private UUID accountTo;     // nullable

    private UUID liabilityId;   // optional

    private UUID fundId;   // optional

    @Enumerated(EnumType.STRING)
    private RecurringPatternType patternType;

    // FIXED
    private Long fixedAmount;

    // CYCLIC
    private Integer cycleLength;
    private String startMonth; // YYYY-MM

    private boolean active;

    /** Ngày gợi ý trong tháng (1–31; tháng ngắn hơn dùng ngày cuối tháng). Spec 005. */
    private int suggestionDay = 1;

    /** Tháng đầu tiên có gợi ý (YYYY-MM), đặt một lần khi tạo (research R3). */
    private String firstSuggestionMonth;

    private String note;

    /** Khác null = đã lưu trữ (xóa mềm khi mục đã có giao dịch). */
    private OffsetDateTime archivedAt;

    @Version
    private Integer version;

    @Column(insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
