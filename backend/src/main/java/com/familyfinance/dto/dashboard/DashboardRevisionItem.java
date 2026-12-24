package com.familyfinance.dto.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.time.OffsetDateTime;

/** Một phiên bản trong lịch sử. content chỉ có khi xem chi tiết một phiên bản. */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DashboardRevisionItem {
    private int version;
    private String summary;
    private String action;
    private Integer restoredFromVersion;
    private UserRef createdBy;
    private OffsetDateTime createdAt;
    private JsonNode content;
}
