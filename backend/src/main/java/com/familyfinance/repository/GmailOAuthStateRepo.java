package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailOAuthState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Phiên liên kết Google (009 research R1). */
public interface GmailOAuthStateRepo extends JpaRepository<GmailOAuthState, String> {

    /**
     * Đánh dấu đã dùng nếu state còn hiệu lực. Trả 1 = hợp lệ (chỉ một callback thắng), 0 = sai / hết hạn / đã dùng.
     * Không dùng RETURNING: gọi trong cùng transaction rồi findById.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE gmail_oauth_states SET used_at = now()
            WHERE state = :state AND used_at IS NULL AND expires_at > now()
            """, nativeQuery = true)
    int markUsed(@Param("state") String state);

    /** Dọn các lần liên kết đã hết hạn. */
    @Transactional
    @Modifying
    @Query(value = "DELETE FROM gmail_oauth_states WHERE expires_at < now() - interval '1 day'", nativeQuery = true)
    int deleteExpired();
}
