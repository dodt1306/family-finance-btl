package com.familyfinance.dto.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.time.OffsetDateTime;

/** Cấu hình dashboard của gia đình. Chưa lưu lần nào: version 0, content null (frontend dựng mặc định, FR-033). */
@Data
@JsonInclude(JsonInclude.Include.ALWAYS)
public class DashboardConfigResponse {
    private int version;
    private JsonNode content;
    private UserRef updatedBy;
    private OffsetDateTime updatedAt;
}
