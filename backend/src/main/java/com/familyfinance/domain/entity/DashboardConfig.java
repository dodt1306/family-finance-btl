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

/**
 * 008: cấu hình dashboard chung của một gia đình (một dòng / gia đình). Chỉ đọc qua JPA; ghi bằng câu lệnh
 * có điều kiện version trong DashboardConfigRepo (khóa lạc quan, research R7).
 */
@Entity
@Table(name = "dashboard_configs")
@Immutable
@Data
public class DashboardConfig {

    @Id
    private UUID familyId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode content;

    private Integer version;
    private UUID updatedBy;
    private OffsetDateTime updatedAt;
}
