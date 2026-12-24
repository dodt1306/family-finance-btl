package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.UUID;

/** Bỏ qua / hoàn tác bỏ qua gợi ý (FR-017, FR-018). */
@Data
public class SuggestionDecisionRequest {

    @NotNull
    private UUID recurringItemId;

    @NotBlank
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String month;

    private Integer decisionVersion;
}
