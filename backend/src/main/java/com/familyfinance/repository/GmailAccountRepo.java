package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Liên kết Gmail (009 data-model §1). Mọi truy cập theo id từ người dùng đi qua {@link #findByIdAndFamilyId}
 * (FR-013). Lease ghi bằng câu UPDATE có điều kiện (research R5).
 */
public interface GmailAccountRepo extends JpaRepository<GmailAccount, Long> {

    /** Các hộp thư của gia đình, liên kết trước đứng trước. */
    List<GmailAccount> findByFamilyIdOrderByLinkedAtAsc(UUID familyId);

    /** Liên kết theo mã, chỉ khi thuộc gia đình. */
    Optional<GmailAccount> findByIdAndFamilyId(Long id, UUID familyId);

    /** Liên kết theo địa chỉ email. */
    Optional<GmailAccount> findByEmailIgnoreCase(String email);

    /** Giành lease: được khi chưa có lượt nào giữ hoặc lease cũ đã hết hạn. Trả 1 = được, 0 = đang có lượt khác. */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_account
            SET current_run_id = :runId, lease_until = now() + make_interval(mins => :minutes)
            WHERE id = :id AND (current_run_id IS NULL OR lease_until < now())
            """, nativeQuery = true)
    int tryAcquireLease(@Param("id") Long id, @Param("runId") UUID runId, @Param("minutes") int minutes);

    /** Gia hạn lease; 0 = liên kết đã bị hủy hoặc lease đã bị lượt khác giành. */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_account SET lease_until = now() + make_interval(mins => :minutes)
            WHERE id = :id AND current_run_id = :runId
            """, nativeQuery = true)
    int renewLease(@Param("id") Long id, @Param("runId") UUID runId, @Param("minutes") int minutes);

    /** Nhả quyền đồng bộ mà lượt chạy đang giữ. */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_account SET current_run_id = NULL, lease_until = NULL
            WHERE id = :id AND current_run_id = :runId
            """, nativeQuery = true)
    int releaseLease(@Param("id") Long id, @Param("runId") UUID runId);

    /** run id đang giữ lease hợp lệ (null nếu không có). */
    @Query(value = """
            SELECT current_run_id FROM gmail_account
            WHERE id = :id AND current_run_id IS NOT NULL AND lease_until >= now()
            """, nativeQuery = true)
    UUID findActiveRunId(@Param("id") Long id);

    /** Liên kết đến hạn đồng bộ tự động, theo thiết lập của gia đình (FR-026, FR-027). */
    @Query(value = """
            SELECT a.id FROM gmail_account a
            LEFT JOIN gmail_sync_settings s ON s.family_id = a.family_id
            WHERE COALESCE(s.auto_sync_enabled, true)
              AND a.paused = false
              AND a.status IN ('INITIAL_SYNC', 'ACTIVE', 'TEMP_ERROR')
              AND a.next_sync_at <= now()
              AND (a.current_run_id IS NULL OR a.lease_until < now())
            ORDER BY a.next_sync_at
            """, nativeQuery = true)
    List<Long> findDueIds();

    /** Đổi chu kỳ: lượt kế tiếp = lần đồng bộ gần nhất + chu kỳ mới (FR-028). */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_account
            SET next_sync_at = COALESCE(last_sync_finished_at, now()) + make_interval(mins => :minutes),
                updated_at = now()
            WHERE family_id = :familyId
            """, nativeQuery = true)
    int rescheduleFamily(@Param("familyId") UUID familyId, @Param("minutes") int minutes);
}
