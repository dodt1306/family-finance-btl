package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;

/** POST /api/liabilities/{id}/installment-principal: sửa gốc mỗi kỳ cho khớp ngân hàng (FR-003). */
@Data
public class InstallmentPrincipalRequest {

    @NotNull
    @Positive
    private Long installmentPrincipal;

    @NotNull
    private LocalDate effectiveDate;

    @NotBlank(message = "Phải nhập lý do sửa gốc mỗi kỳ")
    private String reason;
}
