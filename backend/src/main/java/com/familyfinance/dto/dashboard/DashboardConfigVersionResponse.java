package com.familyfinance.dto.dashboard;

import lombok.Data;

import java.time.OffsetDateTime;

/** Phiên bản hiện tại (frontend hỏi mỗi 30 giây, research R8). */
@Data
public class DashboardConfigVersionResponse {
    private int version;
    private UserRef updatedBy;
    private OffsetDateTime updatedAt;
}
