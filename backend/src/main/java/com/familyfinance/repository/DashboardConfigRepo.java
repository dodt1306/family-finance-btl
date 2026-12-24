package com.familyfinance.repository;

import com.familyfinance.domain.entity.DashboardConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/** Truy vấn bảng dashboard_configs. */
public interface DashboardConfigRepo extends JpaRepository<DashboardConfig, UUID> {

    /** Lưu lần đầu (version 1). Trả 0 nếu gia đình đã có cấu hình (xung đột). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO dashboard_configs (family_id, content, version, updated_by, updated_at)
            VALUES (:familyId, CAST(:content AS jsonb), 1, :userId, now())
            ON CONFLICT (family_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("familyId") UUID familyId, @Param("content") String content,
                       @Param("userId") UUID userId);

    /** Lưu khi version hiện tại đúng bằng baseVersion; trả số dòng đã sửa (0 = xung đột). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE dashboard_configs
            SET content = CAST(:content AS jsonb), version = version + 1, updated_by = :userId, updated_at = now()
            WHERE family_id = :familyId AND version = :baseVersion
            """, nativeQuery = true)
    int updateIfVersion(@Param("familyId") UUID familyId, @Param("baseVersion") int baseVersion,
                        @Param("content") String content, @Param("userId") UUID userId);
}
