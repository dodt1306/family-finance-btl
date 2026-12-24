package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.dashboard.DashboardConfigResponse;
import com.familyfinance.dto.dashboard.DashboardConfigVersionResponse;
import com.familyfinance.dto.dashboard.DashboardRevisionItem;
import com.familyfinance.dto.dashboard.RestoreDashboardConfigRequest;
import com.familyfinance.dto.dashboard.SaveDashboardConfigRequest;
import com.familyfinance.service.dashboard.DashboardConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Cấu hình dashboard chung của gia đình (008, contracts/api.md §C). Mọi thành viên đều đọc / sửa được;
 * gia đình lấy từ JWT.
 */
@RestController
@RequestMapping("/api/dashboard-config")
@RequiredArgsConstructor
public class DashboardConfigController {

    private final DashboardConfigService service;

    /** Cấu hình dashboard hiện tại của gia đình. */
    @GetMapping
    public ApiResponse<DashboardConfigResponse> get() {
        return ApiResponse.success(service.get());
    }

    /** Chỉ lấy số phiên bản, để biết người khác đã sửa hay chưa. */
    @GetMapping("/version")
    public ApiResponse<DashboardConfigVersionResponse> version() {
        return ApiResponse.success(service.version());
    }

    /** Lưu cấu hình mới dựa trên phiên bản đang sửa. */
    @PutMapping
    public ApiResponse<DashboardConfigResponse> save(@Valid @RequestBody SaveDashboardConfigRequest request) {
        return ApiResponse.success(service.save(request));
    }

    /** Các phiên bản gần nhất trong lịch sử. */
    @GetMapping("/revisions")
    public ApiResponse<List<DashboardRevisionItem>> revisions(@RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success(service.revisions(limit));
    }

    /** Nội dung một phiên bản cũ. */
    @GetMapping("/revisions/{version}")
    public ApiResponse<DashboardRevisionItem> revision(@PathVariable int version) {
        return ApiResponse.success(service.revision(version));
    }

    /** Khôi phục cấu hình về một phiên bản cũ. */
    @PostMapping("/restore")
    public ApiResponse<DashboardConfigResponse> restore(@Valid @RequestBody RestoreDashboardConfigRequest request) {
        return ApiResponse.success(service.restore(request));
    }
}
