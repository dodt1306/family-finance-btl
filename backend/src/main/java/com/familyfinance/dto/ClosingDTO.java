package com.familyfinance.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Bản chốt hiệu lực của tháng (POST /close và GET /closing): cùng dạng bản xem trước, thêm
 * closingId, closedAt, closedBy, carryOver (= result, phần chuyển sang tháng sau) và lịch sử.
 * Giữ các trường month, result, carryOver của response chốt tháng cũ.
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class ClosingDTO extends ClosingPreviewDTO {
    private UUID closingId;
    private OffsetDateTime closedAt;
    private UUID closedBy;
    /** Phần chuyển SANG tháng sau (= result, có dấu). */
    private Long carryOver;
    private List<ClosingHistoryItemDTO> history;
}
