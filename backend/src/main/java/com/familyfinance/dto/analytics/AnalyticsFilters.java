package com.familyfinance.dto.analytics;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bộ lọc của một truy vấn chỉ số (contracts/api.md §B). Danh sách rỗng = không lọc. */
@Data
public class AnalyticsFilters {
    private List<String> owner = new ArrayList<>();
    private List<UUID> accountIds = new ArrayList<>();
    private List<String> accountTypes = new ArrayList<>();
    private List<UUID> fundIds = new ArrayList<>();
    private List<String> fundTypes = new ArrayList<>();
    private List<String> expenseGroups = new ArrayList<>();
    private List<UUID> liabilityIds = new ArrayList<>();
    private Boolean includeClosed;

    /** Có lấy cả mục đã đóng không; mặc định là không. */
    public boolean includeClosedOrFalse() {
        return Boolean.TRUE.equals(includeClosed);
    }
}
