package com.familyfinance.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Một kỳ quá hạn hoặc đến hạn trong 30 ngày tới (GET /api/liabilities/overview, upcoming[]). */
@Data
public class UpcomingInstallmentDTO {
    private UUID liabilityId;
    private String name;
    private Integer installmentNo;
    private LocalDate dueDate;
    private long principal;
    private long interest;
    private long total;
    private int overdueDays;
    private boolean hasLoanTerms;
}
