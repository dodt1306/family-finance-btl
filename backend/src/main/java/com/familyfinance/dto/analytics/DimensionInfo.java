package com.familyfinance.dto.analytics;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Một cách nhóm số liệu: khóa và tên hiển thị. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DimensionInfo {
    private String key;
    private String label;
}
