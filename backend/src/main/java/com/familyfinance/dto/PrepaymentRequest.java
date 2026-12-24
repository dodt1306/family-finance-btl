package com.familyfinance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** POST /api/liabilities/{id}/prepayment: trả trước gốc (FR-013). */
@Data
public class PrepaymentRequest {

    private String requestId;

    @NotNull
    @Positive
    private Long amount;

    /** SHORTEN_TERM (mặc định) | REDUCE_INSTALLMENT. */
    @NotNull
    private String mode;

    private UUID accountFrom;

    private UUID fundId;

    @NotNull
    private LocalDate date;

    @Pattern(regexp = "^[0-9]{4}-(0[1-9]|1[0-2])$", message = "Tháng hạch toán dạng YYYY-MM")
    private String closingMonth;

    private String ownerType;

    private String note;
}
