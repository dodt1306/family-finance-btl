package com.familyfinance.dto.dashboard;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** POST /api/dashboard-config/restore. */
@Data
public class RestoreDashboardConfigRequest {

    @NotNull
    @Min(0)
    private Integer baseVersion;

    @NotNull
    @Min(1)
    private Integer version;
}
