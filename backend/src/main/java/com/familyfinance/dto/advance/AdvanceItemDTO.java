package com.familyfinance.dto.advance;

import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** 011 contracts/api.md §B.1: một khoản tạm ứng kèm trạng thái hoàn trả. */
@Data
public class AdvanceItemDTO {

    /** TRANSACTION | OPENING */
    private String itemType;

    private UUID itemId;

    private LocalDate date;

    private String closingMonth;

    private String description;

    private long amount;

    private long paid;

    private long remaining;

    /** UNPAID | PARTIAL | PAID */
    private String status;

    /** Phiên bản giao dịch; null với OPENING. */
    private Integer transactionVersion;
}
