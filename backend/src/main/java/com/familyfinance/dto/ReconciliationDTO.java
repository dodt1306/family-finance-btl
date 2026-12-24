package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Đối soát một tài khoản: số dư cache so với tổng sổ cái (kỳ vọng diff = 0). */
@Data
public class ReconciliationDTO {
    private UUID accountId;
    private String accountName;
    private Long cachedBalance;
    private Long ledgerBalance;
    private Long diff;
}
