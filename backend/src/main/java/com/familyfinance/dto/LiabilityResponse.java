package com.familyfinance.dto;

import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Khoản nợ trả cho frontend (GET /api/liabilities). Cùng tên/kiểu trường JSON với entity Liability
 * trước đây; principalAmount, remainingAmount, status là giá trị tính ra (spec 003 FR-004, FR-007).
 */
@Data
public class LiabilityResponse {
    private UUID id;
    private UUID familyId;
    private String name;
    private String creditorType;
    private Long principalAmount;
    private Long remainingAmount;
    private LocalDate startDate;
    private LocalDate endDate;
    private String status;
    private String note;
    /** 004: khoản nợ có điều khoản khoản vay (lịch trả) — trả nợ qua loan-payment. */
    private boolean hasLoanTerms;
    /** 007: phiên bản cho PUT /api/liabilities/{id}. */
    private Integer version;
}
