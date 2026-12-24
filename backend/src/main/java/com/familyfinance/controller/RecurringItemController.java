package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.RecurringDeleteResultDTO;
import com.familyfinance.dto.RecurringItemDTO;
import com.familyfinance.dto.RecurringItemRequest;
import com.familyfinance.dto.RecurringPreviewItemDTO;
import com.familyfinance.dto.RecurringPreviewRequest;
import com.familyfinance.service.RecurringItemService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Màn hình "Thu chi cố định" (spec 005 US1, contracts B1). */
@RestController
@RequestMapping("/api/recurring-items")
@RequiredArgsConstructor
public class RecurringItemController {

    private final RecurringItemService service;

    /** Danh sách khoản định kỳ. */
    @GetMapping
    public ApiResponse<List<RecurringItemDTO>> list(@RequestParam(defaultValue = "false") boolean includeArchived) {
        return ApiResponse.success(service.list(includeArchived));
    }

    /** Xem trước số tiền các tháng tới theo mẫu lặp đang nhập. */
    @PostMapping("/preview")
    public ApiResponse<List<RecurringPreviewItemDTO>> preview(@Valid @RequestBody RecurringPreviewRequest req) {
        return ApiResponse.success(service.preview(req));
    }

    /** Tạo khoản định kỳ. */
    @PostMapping
    public ApiResponse<RecurringItemDTO> create(@Valid @RequestBody RecurringItemRequest req) {
        return ApiResponse.success(service.create(req));
    }

    /** Sửa khoản định kỳ. */
    @PutMapping("/{id}")
    public ApiResponse<RecurringItemDTO> update(@PathVariable UUID id, @Valid @RequestBody RecurringItemRequest req) {
        return ApiResponse.success(service.update(id, req));
    }

    /** Tạm dừng gợi ý của khoản định kỳ. */
    @PostMapping("/{id}/pause")
    public ApiResponse<RecurringItemDTO> pause(@PathVariable UUID id) {
        return ApiResponse.success(service.pause(id));
    }

    /** Bật lại khoản đang tạm dừng. */
    @PostMapping("/{id}/resume")
    public ApiResponse<RecurringItemDTO> resume(@PathVariable UUID id) {
        return ApiResponse.success(service.resume(id));
    }

    /** Xóa, hoặc lưu trữ nếu khoản đã từng được dùng. */
    @DeleteMapping("/{id}")
    public ApiResponse<RecurringDeleteResultDTO> delete(@PathVariable UUID id) {
        return ApiResponse.success(service.delete(id));
    }
}
