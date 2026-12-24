package com.familyfinance.domain.entity;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 008: một phiên bản trong lịch sử cấu hình dashboard (chỉ ghi thêm). */
@Entity
@Table(name = "dashboard_config_revisions")
@Immutable
@Data
public class DashboardConfigRevision {

    @Id
    private UUID id;
    private UUID familyId;
    private Integer version;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode content;

    private String summary;
    private String action;
    private Integer restoredFromVersion;
    private UUID createdBy;
    private OffsetDateTime createdAt;
}
