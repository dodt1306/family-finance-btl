package com.familyfinance.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** POST /api/liabilities/{id}/rates: đổi lãi suất từ một ngày (FR-008). */
@Data
public class RateChangeRequest {

    @NotNull
    @DecimalMin("0")
    @DecimalMax(value = "100", inclusive = false)
    private BigDecimal annualRate;

    @NotNull
    private LocalDate effectiveDate;

    @NotBlank(message = "Phải nhập lý do đổi lãi suất")
    private String reason;
}
