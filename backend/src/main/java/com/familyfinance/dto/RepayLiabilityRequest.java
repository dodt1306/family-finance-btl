package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Yêu cầu trả nợ theo cách cũ; hiện không nơi nào dùng, thay bằng PayLiabilityRequest. */
@Data
public class RepayLiabilityRequest {

    /**
     * Account dùng để trả (CASH hoặc FUND)
     */
    private UUID fromAccountId;

    /**
     * Số tiền trả
     */
    private long amount;
}
