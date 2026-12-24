package com.familyfinance.repository;

import com.familyfinance.domain.entity.AuthThrottle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

/** Truy vấn bảng auth_throttle. */
public interface AuthThrottleRepo extends JpaRepository<AuthThrottle, String> {

    /** Bộ đếm theo khóa. */
    @Query(value = "SELECT * FROM auth_throttle WHERE key = :key", nativeQuery = true)
    Optional<AuthThrottle> findByKey(@Param("key") String key);

    /** Ghi đè trạng thái bộ đếm (đã tính ở AuthThrottlePolicy). */
    @Modifying
    @Query(value = """
            INSERT INTO auth_throttle (key, attempts, window_started_at, locked_until, updated_at)
            VALUES (:key, :attempts, :windowStartedAt, :lockedUntil, :now)
            ON CONFLICT (key) DO UPDATE SET attempts = EXCLUDED.attempts,
                window_started_at = EXCLUDED.window_started_at,
                locked_until = EXCLUDED.locked_until, updated_at = EXCLUDED.updated_at""", nativeQuery = true)
    void upsert(@Param("key") String key, @Param("attempts") int attempts,
                @Param("windowStartedAt") Instant windowStartedAt, @Param("lockedUntil") Instant lockedUntil,
                @Param("now") Instant now);

    /** Xóa bộ đếm sau khi thành công. */
    @Modifying
    @Query(value = "DELETE FROM auth_throttle WHERE key = :key", nativeQuery = true)
    void deleteByKey(@Param("key") String key);

    /** Dọn bộ đếm cũ, trả về số dòng đã xóa. */
    @Modifying
    @Query(value = "DELETE FROM auth_throttle WHERE updated_at < :cutoff", nativeQuery = true)
    int deleteStale(@Param("cutoff") Instant cutoff);
}
