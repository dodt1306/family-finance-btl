package com.familyfinance.dto.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** PUT /api/dashboard-config (contracts/api.md §C). */
@Data
public class SaveDashboardConfigRequest {

    @NotNull
    @Min(0)
    private Integer baseVersion;

    @NotNull
    private JsonNode content;

    @Pattern(regexp = "SAVE|RESET_DEFAULT")
    private String action;
}
