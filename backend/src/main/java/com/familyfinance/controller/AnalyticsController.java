package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.analytics.AnalyticsBatchRequest;
import com.familyfinance.dto.analytics.AnalyticsBatchResponse;
import com.familyfinance.dto.analytics.AnalyticsCatalogResponse;
import com.familyfinance.service.analytics.AnalyticsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Số liệu cho trang Biểu đồ (008). Gia đình lấy từ JWT (FamilyContext); không nhận familyId từ client.
 * Xem specs/008-finance-analytics-dashboard/contracts/api.md §B.
 */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    /** Danh mục chỉ số, cách nhóm và giới hạn truy vấn mà giao diện được dùng. */
    @GetMapping("/catalog")
    public ApiResponse<AnalyticsCatalogResponse> catalog() {
        return ApiResponse.success(analyticsService.catalog());
    }

    /** Chạy một lô truy vấn số liệu cho các biểu đồ. */
    @PostMapping("/query")
    public ApiResponse<AnalyticsBatchResponse> query(@Valid @RequestBody AnalyticsBatchRequest request) {
        return ApiResponse.success(analyticsService.runBatch(request));
    }
}
