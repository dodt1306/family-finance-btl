package com.familyfinance.dto.analytics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** POST /api/analytics/query. Giới hạn 60 truy vấn được kiểm ở service (ANALYTICS_BATCH_TOO_LARGE). */
@Data
public class AnalyticsBatchRequest {

    @NotEmpty
    @Valid
    private List<AnalyticsQuery> queries = new ArrayList<>();
}
