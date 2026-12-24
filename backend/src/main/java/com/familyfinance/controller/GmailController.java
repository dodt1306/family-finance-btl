package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.gmail.*;
import com.familyfinance.service.gmail.GmailLinkService;
import com.familyfinance.service.gmail.GmailLogService;
import com.familyfinance.service.gmail.GmailMessageService;
import com.familyfinance.service.gmail.GmailSettingsService;
import com.familyfinance.service.gmail.GmailSyncService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * 009 contracts/api.md §B, §D–§F: kết nối Gmail của gia đình đăng nhập. Thay các endpoint cũ /gmail/* (lộ token,
 * không lọc gia đình, sync giả — research R14).
 */
@RestController
@RequestMapping("/api/gmail")
@RequiredArgsConstructor
public class GmailController {

    private final GmailLinkService linkService;
    private final GmailSyncService syncService;
    private final GmailLogService logService;
    private final GmailMessageService messageService;
    private final GmailSettingsService settingsService;

    /* ---------- Liên kết ---------- */

    /** Trạng thái chung của kết nối Gmail. */
    @GetMapping("/overview")
    public ApiResponse<GmailOverviewDTO> overview() {
        return ApiResponse.success(linkService.overview());
    }

    /** Các hộp thư đã liên kết. */
    @GetMapping("/accounts")
    public ApiResponse<List<GmailLinkDTO>> accounts() {
        return ApiResponse.success(linkService.list());
    }

    /** Sửa nhãn hoặc tạm dừng một liên kết. */
    @PatchMapping("/accounts/{id}")
    public ApiResponse<GmailLinkDTO> update(@PathVariable Long id, @Valid @RequestBody GmailLinkUpdateRequest req) {
        return ApiResponse.success(linkService.update(id, req));
    }

    /** Gỡ liên kết hộp thư. */
    @DeleteMapping("/accounts/{id}")
    public ApiResponse<UnlinkResultDTO> unlink(@PathVariable Long id) {
        return ApiResponse.success(linkService.unlink(id));
    }

    /* ---------- Đồng bộ ---------- */

    /** Đồng bộ ngay một hộp thư. */
    @PostMapping("/accounts/{id}/sync")
    public ApiResponse<SyncRunDTO> syncLink(@PathVariable Long id) {
        return ApiResponse.success(syncService.startManual(id));
    }

    /** Đồng bộ ngay mọi hộp thư. */
    @PostMapping("/sync")
    public ApiResponse<SyncAllResultDTO> syncAll() {
        return ApiResponse.success(syncService.startManualAll());
    }

    /** Chi tiết một lượt đồng bộ. */
    @GetMapping("/sync-runs/{runId}")
    public ApiResponse<SyncRunDetailDTO> run(@PathVariable UUID runId) {
        return ApiResponse.success(logService.getRun(runId));
    }

    /** Lịch sử các lượt đồng bộ, có phân trang. */
    @GetMapping("/sync-runs")
    public ApiResponse<SyncRunPageDTO> runs(@RequestParam(required = false) Long linkId,
                                            @RequestParam(defaultValue = "true") boolean onlyChanges,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(logService.listRuns(linkId, onlyChanges, page, size));
    }

    /* ---------- Email lỗi ---------- */

    /** Các email xử lý lỗi. */
    @GetMapping("/messages")
    public ApiResponse<List<GmailMessageDTO>> failedMessages(@RequestParam(defaultValue = "FAILED") String status,
                                                             @RequestParam(required = false) Long linkId) {
        if (!"FAILED".equalsIgnoreCase(status)) {
            throw new IllegalArgumentException("Chỉ hỗ trợ status=FAILED");
        }
        return ApiResponse.success(messageService.listFailed(linkId));
    }

    /** Xử lý lại một email lỗi. */
    @PostMapping("/messages/{id}/retry")
    public ApiResponse<RetryResultDTO> retry(@PathVariable Long id) {
        return ApiResponse.success(messageService.retry(id));
    }

    /** Bỏ qua một email lỗi. */
    @PostMapping("/messages/{id}/ignore")
    public ApiResponse<GmailMessageDTO> ignore(@PathVariable Long id) {
        return ApiResponse.success(messageService.ignore(id));
    }

    /* ---------- Thiết lập ---------- */

    /** Cài đặt đồng bộ của gia đình. */
    @GetMapping("/settings")
    public ApiResponse<GmailSyncSettingsDTO> settings() {
        return ApiResponse.success(settingsService.get());
    }

    /** Lưu cài đặt đồng bộ. */
    @PutMapping("/settings")
    public ApiResponse<GmailSyncSettingsDTO> saveSettings(@Valid @RequestBody GmailSyncSettingsRequest req) {
        return ApiResponse.success(settingsService.update(req));
    }
}
