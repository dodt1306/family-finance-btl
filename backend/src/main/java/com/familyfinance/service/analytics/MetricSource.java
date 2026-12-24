package com.familyfinance.service.analytics;

import com.familyfinance.dto.analytics.SeriesDTO;

import java.util.List;

/** Nguồn số liệu cho một nhóm chỉ số (FLOW / BALANCE / SNAPSHOT / SCHEDULE). Chỉ đọc. */
public interface MetricSource {

    /** Nguồn này có phụ trách chỉ số không. */
    boolean supports(String metric);

    /**
     * Chuỗi số liệu của một chỉ số trong ngữ cảnh đã kiểm tra. Với chỉ số theo thời gian, mỗi chuỗi có
     * values cùng độ dài ctx.periods(); chỉ số SNAPSHOT trả một giá trị mỗi chuỗi.
     */
    List<SeriesDTO> fetch(QueryContext ctx, MetricRegistry.Metric metric);
}
