package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.DashboardResponse;
import com.familyfinance.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** API tổng hợp tháng cho trang Dashboard. */
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService service;

    /** Tổng thu, chi, phân bổ và phần còn lại của tháng. */
    @GetMapping
    public ApiResponse<DashboardResponse> get(@RequestParam UUID familyId,
                                              @RequestParam String month) {
        return ApiResponse.success(service.getDashboard(familyId, month));
    }
}
