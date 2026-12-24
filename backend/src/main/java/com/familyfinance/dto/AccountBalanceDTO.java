package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.UUID;

/** Số dư của một tài khoản cho báo cáo. */
@Data
@AllArgsConstructor
public class AccountBalanceDTO {
    private UUID accountId;
    private String name;
    private String type;
    private long balance;
}