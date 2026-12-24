package com.familyfinance.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Một chuỗi số liệu: một chỉ số (và một nhóm nếu có groupBy). values cùng độ dài periods
 * (FLOW: 0 khi không có dữ liệu; BALANCE: null ở tháng tương lai). Chỉ số SNAPSHOT có một giá trị
 * và có thể kèm items (chi tiết từng tài khoản / quỹ / sổ / khoản vay).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SeriesDTO {
    private String metric;
    private String group;
    private String label;
    private List<Number> values = new ArrayList<>();
    private List<Map<String, Object>> items;

    /** Chuỗi số liệu chỉ có giá trị, không kèm dữ liệu chi tiết. */
    public SeriesDTO(String metric, String group, String label, List<Number> values) {
        this(metric, group, label, values, null);
    }
}
