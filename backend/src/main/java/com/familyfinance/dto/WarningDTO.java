package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** 007: cảnh báo không chặn ghi (hiện: FUND_NEGATIVE khi khoản chi làm quỹ âm). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WarningDTO {
    private String code;
    private UUID fundId;
    private String fundName;
    private Long balance;
}
