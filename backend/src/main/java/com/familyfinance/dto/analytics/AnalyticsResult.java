package com.familyfinance.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Kết quả của một truy vấn. status OK | ERROR; lỗi một truy vấn không làm hỏng batch (FR-008). */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AnalyticsResult {
    private String id;
    private String status;
    private AnalyticsError error;
    private List<String> periods;
    private List<SeriesDTO> series = new ArrayList<>();
    private List<SeriesDTO> compareSeries;
    private List<String> notApplied = new ArrayList<>();
    private ResultMeta meta;

    /** Kết quả lỗi của một truy vấn, không làm hỏng các truy vấn khác trong lô. */
    public static AnalyticsResult error(String id, String code, String message) {
        AnalyticsResult r = new AnalyticsResult();
        r.setId(id);
        r.setStatus("ERROR");
        r.setError(new AnalyticsError(code, message));
        r.setSeries(null);
        r.setNotApplied(null);
        return r;
    }
}
