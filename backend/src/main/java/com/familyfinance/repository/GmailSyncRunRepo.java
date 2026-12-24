package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailSyncRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lượt đồng bộ Gmail (009 data-model §4). */
public interface GmailSyncRunRepo extends JpaRepository<GmailSyncRun, UUID> {

    /** Lượt đồng bộ theo mã, chỉ khi thuộc gia đình. */
    Optional<GmailSyncRun> findByIdAndFamilyId(UUID id, UUID familyId);

    /** Lượt gần nhất của hộp thư. */
    Optional<GmailSyncRun> findFirstByLinkIdOrderByStartedAtDesc(Long linkId);

    /** Các lượt theo danh sách mã. */
    List<GmailSyncRun> findByIdIn(Collection<UUID> ids);

    /** Nhật ký: mới nhất trước; linkId null = mọi hộp thư; onlyChanges ẩn lượt rỗng (research R18). */
    @Query("""
            SELECT r FROM GmailSyncRun r
            WHERE r.familyId = :familyId
              AND (:linkId IS NULL OR r.linkId = :linkId)
              AND (:onlyChanges = false OR r.hasChanges = true)
            ORDER BY r.startedAt DESC
            """)
    Page<GmailSyncRun> search(@Param("familyId") UUID familyId, @Param("linkId") Long linkId,
                              @Param("onlyChanges") boolean onlyChanges, Pageable pageable);

    /** Dọn lịch sử đồng bộ cũ. */
    @Transactional
    @Modifying
    @Query(value = "DELETE FROM gmail_sync_runs WHERE started_at < :before", nativeQuery = true)
    int deleteOlderThan(@Param("before") Instant before);

    /** Đóng lượt cũ còn RUNNING khi lease của nó đã hết hạn và bị giành lại. */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_sync_runs SET status = 'CANCELLED', finished_at = now(), error_code = 'LEASE_LOST',
                   has_changes = true
            WHERE id = :runId AND status = 'RUNNING'
            """, nativeQuery = true)
    int cancelIfRunning(@Param("runId") UUID runId);
}
