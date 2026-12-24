package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.ClosingDTO;
import com.familyfinance.dto.ClosingPreviewDTO;
import com.familyfinance.dto.ReopenRequest;
import com.familyfinance.dto.ReopenResultDTO;
import com.familyfinance.service.MonthClosingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Chốt số dư hằng tháng (US3). Tháng dạng YYYY-MM; gia đình lấy từ người đăng nhập. */
@RestController
@RequestMapping("/api/months")
@RequiredArgsConstructor
public class MonthController {

    private final MonthClosingService service;

    /** Xem trước kết quả chốt sổ của tháng. */
    @GetMapping("/{month}/closing/preview")
    public ApiResponse<ClosingPreviewDTO> preview(@PathVariable String month) {
        return ApiResponse.success(service.preview(month));
    }

    /** Giữ path cũ; familyId trên query thành tùy chọn và phải khớp gia đình đăng nhập. */
    @PostMapping("/{month}/close")
    public ApiResponse<ClosingDTO> close(@PathVariable String month,
                                         @RequestParam(required = false) UUID familyId) {
        return ApiResponse.success(service.close(familyId, month));
    }

    /** Mở lại tháng đã chốt, bắt buộc có lý do. */
    @PostMapping("/{month}/reopen")
    public ApiResponse<ReopenResultDTO> reopen(@PathVariable String month,
                                               @Valid @RequestBody ReopenRequest request) {
        return ApiResponse.success(service.reopen(month, request.getReason()));
    }

    /** Bản chốt đang hiệu lực và lịch sử chốt của tháng. */
    @GetMapping("/{month}/closing")
    public ApiResponse<ClosingDTO> closing(@PathVariable String month) {
        return ApiResponse.success(service.getClosing(month));
    }
}
