package com.familyfinance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

/** POST /api/liabilities/{id}/reconcile: đối chiếu dư nợ ngân hàng (FR-016). */
@Data
public class ReconcileRequest {

    @NotNull
    @PositiveOrZero
    private Long bankBalance;

    private Boolean confirmAdjustment;

    private String reason;
}
