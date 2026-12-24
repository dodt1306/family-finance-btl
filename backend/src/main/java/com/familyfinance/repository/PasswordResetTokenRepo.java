package com.familyfinance.repository;

import com.familyfinance.domain.entity.PasswordResetToken;
import com.familyfinance.domain.enumtype.MailStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng password_reset_tokens. */
public interface PasswordResetTokenRepo extends JpaRepository<PasswordResetToken, UUID> {

    /** Yêu cầu theo mã băm của token. */
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Số thư khôi phục được tính vào giới hạn (QUEUED / SENT) kể từ since (FR-036). Thư lỗi không bị tính. */
    @Query(value = """
            SELECT count(*) FROM password_reset_tokens
            WHERE user_id = :userId AND created_at > :since AND mail_status IN ('QUEUED', 'SENT')""",
            nativeQuery = true)
    long countRecentCounted(@Param("userId") UUID userId, @Param("since") Instant since);

    /** Yêu cầu mới làm mọi liên kết cũ chưa dùng hết hiệu lực. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE password_reset_tokens SET status = 'SUPERSEDED' WHERE user_id = :userId AND status = 'PENDING'",
            nativeQuery = true)
    int supersedePending(@Param("userId") UUID userId);

    /** Đánh dấu đã dùng; trả về 0 nếu token không còn dùng được. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE password_reset_tokens SET status = 'USED', used_at = :now
            WHERE id = :id AND status = 'PENDING' AND expires_at > :now""", nativeQuery = true)
    int markUsed(@Param("id") UUID id, @Param("now") Instant now);

    /** Ghi kết quả gửi thư. */
    @Modifying
    @Query("UPDATE PasswordResetToken t SET t.mailStatus = :status, t.mailError = :error WHERE t.id = :id")
    int updateMailStatus(@Param("id") UUID id, @Param("status") MailStatus status, @Param("error") String error);

    /** Dọn các yêu cầu cũ. */
    @Modifying
    @Query(value = "DELETE FROM password_reset_tokens WHERE created_at < :cutoff", nativeQuery = true)
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
