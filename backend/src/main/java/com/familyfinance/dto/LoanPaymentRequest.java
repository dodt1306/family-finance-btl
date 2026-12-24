package com.familyfinance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/**
 * POST /api/liabilities/{id}/loan-payment (và /loan-payment/update): trả một kỳ nợ vay, tách gốc / lãi
 * (004 US2). Với update: thêm paymentGroup và phiên bản đang sửa của từng giao dịch.
 */
@Data
public class LoanPaymentRequest {

    private String requestId;

    @NotNull
    private Integer installmentNo;

    @NotNull
    @PositiveOrZero
    private Long principal;

    @NotNull
    @PositiveOrZero
    private Long interest;

    private UUID accountFrom;

    private UUID fundId;

    @NotNull
    private LocalDate date;

    @Pattern(regexp = "^[0-9]{4}-(0[1-9]|1[0-2])$", message = "Tháng hạch toán dạng YYYY-MM")
    private String closingMonth;

    private String ownerType;

    private String note;

    /* ===== Chỉ khi sửa ===== */
    private UUID paymentGroup;
    private Integer expectedPrincipalVersion;
    private Integer expectedInterestVersion;
}
