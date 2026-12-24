package com.familyfinance.dto.analytics;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** Kết quả của cả lô truy vấn số liệu. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnalyticsBatchResponse {
    private List<AnalyticsResult> results = new ArrayList<>();
}
