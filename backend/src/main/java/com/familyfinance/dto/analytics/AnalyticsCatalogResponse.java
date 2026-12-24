package com.familyfinance.dto.analytics;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/** Danh mục chỉ số, cách nhóm và giới hạn truy vấn. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnalyticsCatalogResponse {
    private List<MetricInfo> metrics;
    private List<DimensionInfo> dimensions;
    private List<String> granularities;
    private Map<String, Integer> limits;
}
