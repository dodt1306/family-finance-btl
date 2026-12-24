package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Yêu cầu nạp tiền vào quỹ theo cách cũ; hiện không nơi nào dùng, thay bằng FundMovementRequest. */
@Data
public class FundAllocateRequest {
    private UUID familyId;
    private UUID fromAccount;
    private Long amount;
}
