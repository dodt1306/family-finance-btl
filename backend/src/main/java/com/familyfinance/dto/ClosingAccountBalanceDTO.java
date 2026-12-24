package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Số dư một tài khoản trong bản xem trước / bản chốt tháng. closingBalance = opening + increase - decrease. */
@Data
public class ClosingAccountBalanceDTO {
    private UUID accountId;
    private String accountName;
    /** SPENDABLE | RESERVE | ADVANCE */
    private String group;
    private Long openingBalance;
    private Long totalIncrease;
    private Long totalDecrease;
    private Long closingBalance;
}
