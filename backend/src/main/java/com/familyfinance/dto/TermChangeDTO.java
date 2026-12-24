package com.familyfinance.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Một lần đổi lãi suất / gốc mỗi kỳ (FR-008: ai đổi, khi nào, từ ngày nào). */
@Data
public class TermChangeDTO {
    private UUID id;
    /** RATE | INSTALLMENT_PRINCIPAL. */
    private String kind;
    private BigDecimal value;
    private LocalDate effectiveDate;
    /** INITIAL | USER | PREPAYMENT. */
    private String source;
    private String reason;
    private UUID createdBy;
    private String createdByName;
    private OffsetDateTime createdAt;
}
