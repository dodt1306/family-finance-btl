package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Kết quả mở lại tháng đã chốt. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReopenResultDTO {
    private String month;
    private String periodStatus;
    private UUID supersededClosingId;
}
