package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** Số nợ còn lại tại cuối một tháng. */
@Data
@AllArgsConstructor
public class LiabilityProgressDTO {
    private String month;
    private long paid;
    private long remaining;
}
