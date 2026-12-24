package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Số tiền dự kiến của một tháng khi xem trước khoản định kỳ. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecurringPreviewItemDTO {
    private String month;
    private long amount;
    private int cycleIndex;
}
