package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.FundType;
import lombok.Data;

import java.util.UUID;

/**
 * Quỹ trả cho frontend (GET /api/funds). Giữ đủ tên / kiểu trường JSON của entity Fund mà endpoint
 * trả trước 007 (Nguyên tắc I); các trường từ targetAmount trở đi là mới.
 */
@Data
public class FundResponse {
    private UUID id;
    private UUID familyId;
    private UUID accountId;
    private UUID liabilityId;
    private String name;
    private FundType type;
    private Boolean locked;

    private Long targetAmount;
    private String note;
    private boolean closed;
    private Integer version;
    /** Số dư thực của quỹ (fn_fund_balance). */
    private long balance;
}
