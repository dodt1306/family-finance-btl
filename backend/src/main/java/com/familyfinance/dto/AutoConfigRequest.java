package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Yêu cầu tạo / cập nhật cấu hình tự gắn đơn hàng. */
@Data
public class AutoConfigRequest {
    private UUID familyId;
    private UUID liabilityId;
    private String type;     // ví dụ: DEFAULT
    private Boolean enabled; // true/false
}