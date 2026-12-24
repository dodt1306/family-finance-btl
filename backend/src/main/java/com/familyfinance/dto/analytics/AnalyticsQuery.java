package com.familyfinance.dto.analytics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Một truy vấn chỉ số trong batch (data-model §7, contracts/api.md §B). */
@Data
public class AnalyticsQuery {

    @NotBlank
    @Size(max = 80)
    private String id;

    @NotEmpty
    private List<@NotBlank String> metrics = new ArrayList<>();

    /** Chiều nhóm; mặc định "time". */
    private String groupBy;

    @Pattern(regexp = "MONTH|QUARTER|YEAR|DAY")
    private String granularity;

    @Pattern(regexp = "^\\d{4}-\\d{2}$")
    private String from;

    @Pattern(regexp = "^\\d{4}-\\d{2}$")
    private String to;

    /** Chỉ dùng với granularity = DAY. */
    @Pattern(regexp = "^\\d{4}-\\d{2}$")
    private String month;

    @Valid
    private AnalyticsFilters filters;

    @Pattern(regexp = "PREVIOUS|YOY")
    private String compare;

    /** Cách nhóm, mặc định theo thời gian. */
    public String groupByOrTime() {
        return groupBy == null || groupBy.isBlank() ? "time" : groupBy;
    }

    /** Độ chi tiết thời gian, mặc định theo tháng. */
    public String granularityOrMonth() {
        return granularity == null || granularity.isBlank() ? "MONTH" : granularity;
    }

    /** Bộ lọc, không bao giờ null. */
    public AnalyticsFilters filtersOrEmpty() {
        return filters != null ? filters : new AnalyticsFilters();
    }
}
