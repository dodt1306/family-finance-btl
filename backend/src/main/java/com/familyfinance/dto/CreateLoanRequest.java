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

/** POST /api/liabilities/loans: tạo khoản vay mới có lịch trả (004 US1). */
@Data
public class CreateLoanRequest {

    @NotBlank
    private String name;

    /** BANK (mặc định) | PARENTS | PERSON. */
    private String creditorType;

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

    /** Gốc mỗi kỳ; null thì tính ceil(số tiền vay / số kỳ / 1.000) × 1.000. */
    @Positive
    private Long installmentPrincipal;

    /** Dư nợ hiện tại (khoản vay đang trả dở); null = số tiền vay. */
    @Positive
    private Long currentBalance;

    /** Ngày đến hạn của kỳ đã trả gần nhất (khoản vay đang trả dở). */
    private LocalDate lastPaidDueDate;

    private String requestId;
}
