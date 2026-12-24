package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Kết quả phân bổ quỹ: mã lô và tình trạng mới của tài khoản chứa. */
@Data
public class FundMovementResultDTO {
    private UUID batchId;
    private FundOverviewDTO.AccountGroup account;
}
