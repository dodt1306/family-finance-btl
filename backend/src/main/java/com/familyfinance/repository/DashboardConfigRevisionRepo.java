package com.familyfinance.repository;

import com.familyfinance.domain.entity.DashboardConfigRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng dashboard_config_revisions. */
public interface DashboardConfigRevisionRepo extends JpaRepository<DashboardConfigRevision, UUID> {

    /** Các phiên bản mới nhất. */
    @Query(value = """
            SELECT * FROM dashboard_config_revisions WHERE family_id = :familyId
            ORDER BY version DESC LIMIT :limit
            """, nativeQuery = true)
    List<DashboardConfigRevision> latest(@Param("familyId") UUID familyId, @Param("limit") int limit);

    /** Một phiên bản cụ thể. */
    Optional<DashboardConfigRevision> findByFamilyIdAndVersion(UUID familyId, Integer version);

    /** Thêm một phiên bản vào lịch sử. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO dashboard_config_revisions
                (family_id, version, content, summary, action, restored_from_version, created_by)
            VALUES (:familyId, :version, CAST(:content AS jsonb), :summary, :action, :restoredFrom, :userId)
            """, nativeQuery = true)
    void append(@Param("familyId") UUID familyId, @Param("version") int version, @Param("content") String content,
                @Param("summary") String summary, @Param("action") String action,
                @Param("restoredFrom") Integer restoredFrom, @Param("userId") UUID userId);

    /** Cắt bớt: giữ keep phiên bản gần nhất (thao tác DELETE duy nhất được phép trên bảng này). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            DELETE FROM dashboard_config_revisions
            WHERE family_id = :familyId
              AND version <= (SELECT max(version) FROM dashboard_config_revisions WHERE family_id = :familyId) - :keep
            """, nativeQuery = true)
    int pruneKeep(@Param("familyId") UUID familyId, @Param("keep") int keep);
}
