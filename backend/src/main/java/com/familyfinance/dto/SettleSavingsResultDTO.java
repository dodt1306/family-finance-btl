package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Kết quả tất toán sổ tiết kiệm. */
@Data
public class SettleSavingsResultDTO {
    private UUID interestTransactionId;
    private UUID transferTransactionId;
    private AccountResponse account;
}
