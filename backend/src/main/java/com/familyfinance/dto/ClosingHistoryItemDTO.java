package com.familyfinance.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Một bản chốt đã bị thay thế khi mở lại tháng (spec FR-018). */
@Data
public class ClosingHistoryItemDTO {
    private UUID closingId;
    private Long result;
    private OffsetDateTime closedAt;
    private UUID closedBy;
    private OffsetDateTime supersededAt;
    private UUID supersededBy;
    private String supersededReason;
}
