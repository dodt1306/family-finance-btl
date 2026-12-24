package com.familyfinance.repository;

import com.familyfinance.domain.entity.UserSession;
import com.familyfinance.domain.enumtype.SessionRevokeReason;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng user_sessions. */
public interface UserSessionRepo extends JpaRepository<UserSession, UUID> {

    /** Truy vấn duy nhất mỗi request đã xác thực (research R1): phiên + người dùng + gia đình. */
    @Query("SELECT s FROM UserSession s JOIN FETCH s.user u LEFT JOIN FETCH u.family WHERE s.id = :id")
    Optional<UserSession> findWithUser(@Param("id") UUID id);

    /** Ghi lần hoạt động cuối, bỏ qua nếu vừa ghi gần đây. */
    @Modifying
    @Query("UPDATE UserSession s SET s.lastSeenAt = :now WHERE s.id = :id AND s.lastSeenAt < :notBefore")
    int touch(@Param("id") UUID id, @Param("now") Instant now, @Param("notBefore") Instant notBefore);

    /** Thu hồi một phiên. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE UserSession s SET s.revokedAt = :now, s.revokeReason = :reason
            WHERE s.id = :id AND s.revokedAt IS NULL""")
    int revoke(@Param("id") UUID id, @Param("now") Instant now, @Param("reason") SessionRevokeReason reason);

    /** Thu hồi mọi phiên còn hiệu lực của người dùng, trừ keepId (null = thu hồi tất cả). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE UserSession s SET s.revokedAt = :now, s.revokeReason = :reason
            WHERE s.user.id = :userId AND s.revokedAt IS NULL AND s.expiresAt > :now
              AND (:keepId IS NULL OR s.id <> :keepId)""")
    int revokeAllExcept(@Param("userId") UUID userId, @Param("keepId") UUID keepId,
                        @Param("now") Instant now, @Param("reason") SessionRevokeReason reason);

    /** Dọn phiên cũ. */
    @Modifying
    @Query("DELETE FROM UserSession s WHERE s.expiresAt < :cutoff OR s.revokedAt < :cutoff")
    int deleteStale(@Param("cutoff") Instant cutoff);
}
