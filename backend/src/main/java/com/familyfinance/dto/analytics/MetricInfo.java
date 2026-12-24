package com.familyfinance.dto.analytics;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Mô tả một chỉ số cho frontend (GET /api/analytics/catalog). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MetricInfo {
    private String key;
    private String label;
    /** FLOW | BALANCE | SNAPSHOT | SCHEDULE */
    private String kind;
    /** VND | PERCENT | COUNT */
    private String unit;
    private List<String> dimensions;
    private List<String> filters;
}
