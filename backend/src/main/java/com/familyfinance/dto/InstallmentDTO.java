package com.familyfinance.dto;

import lombok.Data;

import java.time.LocalDate;

/** Một kỳ trả nợ (tính ra, không lưu): số theo lịch + số đã trả + trạng thái (research R5). */
@Data
public class InstallmentDTO {
    private int installmentNo;
    private LocalDate periodStart;
    private LocalDate dueDate;
    private int interestDays;
    private long openingBalance;
    private long principal;
    private long interest;
    private long total;
    private long closingBalance;
    /** PAID_BEFORE_TRACKING | UPCOMING | DUE | OVERDUE | PAID | PAID_LATE | PARTIAL. */
    private String status;
    private long paidPrincipal;
    private long paidInterest;
    private LocalDate paidDate;
    private int overdueDays;
}
