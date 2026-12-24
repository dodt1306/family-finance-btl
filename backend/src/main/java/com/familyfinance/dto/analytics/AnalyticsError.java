package com.familyfinance.dto.analytics;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Lỗi của một truy vấn trong batch: cùng dạng {code, message} với ApiResponse.error. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnalyticsError {
    private String code;
    private String message;
}
