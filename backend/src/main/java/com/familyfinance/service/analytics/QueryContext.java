package com.familyfinance.service.analytics;

import com.familyfinance.dto.analytics.AnalyticsFilters;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Ngữ cảnh chạy một truy vấn (một khoảng — khoảng chính hoặc khoảng so sánh). filters đã bỏ id không thuộc gia đình.
 * cache dùng chung trong cả batch để nhiều chỉ số / ô không đọc lại cùng dữ liệu.
 */
public record QueryContext(
        UUID familyId,
        String groupBy,
        String granularity,
        PeriodMath.Range range,
        List<String> periods,
        AnalyticsFilters filters,
        LocalDate today,
        Map<String, Object> cache
) {

    /** Tháng hiện tại. */
    public YearMonth thisMonth() {
        return YearMonth.from(today);
    }

    /** Tháng cuối cùng có số liệu thật. */
    public String untilKey() {
        return thisMonth().toString();
    }

    /** Truy vấn theo ngày hay không. */
    public boolean isDaily() {
        return PeriodMath.DAY.equals(granularity);
    }

    /** Kỳ (đã gộp) của một tháng hoặc một ngày. */
    public String periodOf(String month, LocalDate date) {
        if (isDaily()) {
            return date.toString();
        }
        return PeriodMath.bucket(month, granularity);
    }

    /** Không dùng computeIfAbsent: loader có thể gọi lồng cached() (ví dụ sổ tiết kiệm đọc tổng quan tài khoản). */
    @SuppressWarnings("unchecked")
    public <T> T cached(String key, Supplier<T> loader) {
        if (cache.containsKey(key)) {
            return (T) cache.get(key);
        }
        T value = loader.get();
        cache.put(key, value);
        return value;
    }

    /** Bộ nhớ tạm mới cho một lô truy vấn. */
    public static Map<String, Object> newCache() {
        return new HashMap<>();
    }
}
