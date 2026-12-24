package com.familyfinance.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/** Quy tắc tự gắn đơn vào khoản nợ. 009: thêm liabilityName / liabilityStatus (chỉ thêm trường, Nguyên tắc I). */
@Data
@NoArgsConstructor
public class AutoConfigResponse {
    private UUID id;
    private UUID familyId;
    private UUID liabilityId;
    private String type;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /* 009 */
    private String liabilityName;
    /** ACTIVE | PAID_OFF; null nếu khoản nợ không còn. */
    private String liabilityStatus;
}
