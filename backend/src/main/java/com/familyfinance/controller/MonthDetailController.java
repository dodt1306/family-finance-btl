package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.MonthDetailResponse;
import com.familyfinance.service.MonthDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** API chi tiết một tháng: tổng hợp và danh sách giao dịch. */
@RestController
@RequestMapping("/api/months")
@RequiredArgsConstructor
public class MonthDetailController {

    private final MonthDetailService service;

    /** includeVoided (tùy chọn, mặc định false): thêm giao dịch đã hủy vào danh sách để xem lại lịch sử. */
    @GetMapping("/{month}/detail")
    public ApiResponse<MonthDetailResponse> detail(@PathVariable String month,
                                                   @RequestParam UUID familyId,
                                                   @RequestParam(defaultValue = "false") boolean includeVoided) {
        return ApiResponse.success(service.getDetail(familyId, month, includeVoided));
    }
}
