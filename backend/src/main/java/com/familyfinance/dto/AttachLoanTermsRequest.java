package com.familyfinance.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** PUT /api/liabilities/{id}/loan-terms: bổ sung điều khoản cho khoản nợ có sẵn (FR-004). */
@Data
public class AttachLoanTermsRequest {

    @NotBlank
    private String contractNo;

    private String lender;

    @NotNull
    @Positive
    private Long loanAmount;

    @NotNull
    @DecimalMin("0")
    @DecimalMax(value = "100", inclusive = false)
    private BigDecimal annualRate;

    @NotNull
    private LocalDate loanDate;

    @NotNull
    private LocalDate maturityDate;

    @NotNull
    @Min(1)
    @Max(31)
    private Integer paymentDay;

    @Positive
    private Long installmentPrincipal;

    /** Dư nợ hiện tại theo ngân hàng; null = số còn lại của hệ thống. */
    @Positive
    private Long currentBalance;

    private LocalDate lastPaidDueDate;

    /** Xác nhận ghi điều chỉnh MANUAL_ADJUST khi dư nợ khai báo khác số còn lại. */
    private Boolean confirmAdjustment;

    /** Lý do điều chỉnh (bắt buộc khi có chênh lệch). */
    private String reason;

    private String requestId;
}
