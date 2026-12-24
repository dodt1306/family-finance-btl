package com.familyfinance.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * GET /api/liabilities/{id}/payment-suggestion: số gợi ý cho kỳ chưa trả sớm nhất (FR-009).
 * installmentNo null = đã trả hết lịch.
 */
@Data
public class PaymentSuggestionDTO {
    private Integer installmentNo;
    private LocalDate dueDate;
    private long principal;
    private long interest;
    private long total;
    private LocalDate paymentDate;
    private String closingMonth;
    /** Kỳ có ngày đến hạn trong tháng của paymentDate đã trả. */
    private boolean currentMonthAlreadyPaid;
    /** Kỳ gợi ý đã trả một phần: số gợi ý là phần còn thiếu. */
    private boolean partial;
    private String status;
    private int overdueDays;
    private String contractNo;
}
