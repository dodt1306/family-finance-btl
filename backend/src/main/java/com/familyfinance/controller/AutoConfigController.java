package com.familyfinance.controller;

import com.familyfinance.dto.AutoConfigRequest;
import com.familyfinance.dto.AutoConfigResponse;
import com.familyfinance.service.AutoConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** API cấu hình tự gắn đơn hàng từ Gmail vào khoản nợ. */
@RestController
@RequestMapping("/api/auto-configs")
@RequiredArgsConstructor
public class AutoConfigController {

    private final AutoConfigService autoConfigService;

    /** Danh sách cấu hình của gia đình. */
    @GetMapping
    public List<AutoConfigResponse> list(@RequestParam(required = false) UUID familyId) {
        return autoConfigService.listByFamilyId(familyId);
    }

    /** Tạo mới hoặc cập nhật cấu hình theo loại. */
    @PostMapping
    public AutoConfigResponse upsert(@RequestBody AutoConfigRequest req) {
        return autoConfigService.upsert(req);
    }

    /** Bật / tắt một cấu hình. */
    @PatchMapping("/{id}/toggle")
    public AutoConfigResponse toggle(@PathVariable UUID id,
                                     @RequestParam boolean enabled) {
        return autoConfigService.toggle(id, enabled);
    }

    /** Xóa một cấu hình. */
    @DeleteMapping("/{id}")
    public void delete(@PathVariable UUID id) {
        autoConfigService.delete(id);
    }
}