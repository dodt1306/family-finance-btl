package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.FundHistoryDTO;
import com.familyfinance.dto.FundMovementRequest;
import com.familyfinance.dto.FundMovementResultDTO;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.FundResponse;
import com.familyfinance.dto.FundUpsertRequest;
import com.familyfinance.dto.VersionRequest;
import com.familyfinance.service.FundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Quỹ (007). GET /api/funds giữ đủ các trường JSON cũ, nay trả DTO thay vì entity, chỉ quỹ của gia đình
 * hiện tại, mặc định ẩn quỹ đã đóng (contracts mục A).
 */
@RestController
@RequestMapping("/api/funds")
@RequiredArgsConstructor
public class FundsController {

    private final FundService fundService;

    /** Danh sách quỹ. */
    @GetMapping
    public ApiResponse<List<FundResponse>> list(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return ApiResponse.success(fundService.list(includeClosed));
    }

    /** Tổng quan quỹ theo tài khoản chứa, kèm phần chưa phân bổ. */
    @GetMapping("/overview")
    public ApiResponse<FundOverviewDTO> overview(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return ApiResponse.success(fundService.overview(includeClosed));
    }

    /** Tạo quỹ mới trong một tài khoản. */
    @PostMapping
    public ApiResponse<FundResponse> create(@Valid @RequestBody FundUpsertRequest request) {
        return ApiResponse.success(fundService.create(request));
    }

    /** Sửa quỹ. */
    @PutMapping("/{id}")
    public ApiResponse<FundResponse> update(@PathVariable UUID id, @Valid @RequestBody FundUpsertRequest request) {
        return ApiResponse.success(fundService.update(id, request));
    }

    /** Khóa quỹ: không cho chi tiền từ quỹ. */
    @PostMapping("/{id}/lock")
    public ApiResponse<FundResponse> lock(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(fundService.setLocked(id, request.getVersion(), true));
    }

    /** Mở khóa quỹ. */
    @PostMapping("/{id}/unlock")
    public ApiResponse<FundResponse> unlock(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(fundService.setLocked(id, request.getVersion(), false));
    }

    /** Đóng quỹ. */
    @PostMapping("/{id}/close")
    public ApiResponse<FundResponse> close(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(fundService.close(id, request.getVersion()));
    }

    /** Mở lại quỹ đã đóng. */
    @PostMapping("/{id}/reopen")
    public ApiResponse<FundResponse> reopen(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(fundService.reopen(id, request.getVersion()));
    }

    /** Phân bổ hoặc chuyển tiền giữa các quỹ cùng tài khoản. */
    @PostMapping("/movements")
    public ApiResponse<FundMovementResultDTO> move(@Valid @RequestBody FundMovementRequest request) {
        return ApiResponse.success(fundService.move(request));
    }

    /** Hủy một lần phân bổ (cả lô). */
    @DeleteMapping("/movements/{batchId}")
    public ApiResponse<FundMovementResultDTO> reverse(@PathVariable UUID batchId) {
        return ApiResponse.success(fundService.reverseBatch(batchId));
    }

    /** Lịch sử biến động của quỹ. */
    @GetMapping("/{id}/history")
    public ApiResponse<FundHistoryDTO> history(@PathVariable UUID id,
                                               @RequestParam(required = false) String month,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.success(fundService.history(id, month, page, size));
    }
}
