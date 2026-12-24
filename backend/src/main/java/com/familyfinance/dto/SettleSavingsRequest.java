package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** POST /api/accounts/{id}/settle: ghi thu lãi, chuyển toàn bộ số dư, đóng sổ (FR-019a). */
@Data
public class SettleSavingsRequest {
    @NotNull(message = "Tiền lãi là bắt buộc (có thể 0)")
    @PositiveOrZero(message = "Tiền lãi không âm")
    private Long interest;

    @NotNull(message = "Chọn tài khoản nhận")
    private UUID targetAccountId;

    private LocalDate date;

    @NotBlank(message = "Thiếu requestId")
    private String requestId;
}
