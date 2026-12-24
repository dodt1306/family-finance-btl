package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.RecurringPatternType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Xem trước số tiền các tháng tới, không lưu (FR-007). */
@Data
public class RecurringPreviewRequest {

    @NotNull
    private RecurringPatternType patternType;

    private Long fixedAmount;

    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String startMonth;

    private List<Long> cycleAmounts = new ArrayList<>();

    /** Mặc định tháng kế tiếp. */
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String fromMonth;

    @Min(1)
    @Max(24)
    private Integer months = 6;
}
