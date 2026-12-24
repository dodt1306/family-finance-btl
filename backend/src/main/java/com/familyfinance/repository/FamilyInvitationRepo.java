package com.familyfinance.repository;

import com.familyfinance.domain.entity.FamilyInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng family_invitations. */
public interface FamilyInvitationRepo extends JpaRepository<FamilyInvitation, UUID> {

    /** Lời mời theo mã. */
    Optional<FamilyInvitation> findByCode(String code);

    /** Lời mời đã tạo bởi cùng một yêu cầu (chống tạo trùng). */
    Optional<FamilyInvitation> findByFamilyIdAndRequestId(UUID familyId, UUID requestId);

    /** Mã mời đã tồn tại chưa. */
    boolean existsByCode(String code);

    /** Lời mời đang chờ còn hiệu lực, mới nhất trước. */
    @Query("""
            SELECT i FROM FamilyInvitation i
            WHERE i.familyId = :familyId AND i.status = com.familyfinance.domain.enumtype.InvitationStatus.PENDING
              AND i.expiresAt > :now
            ORDER BY i.createdAt DESC""")
    List<FamilyInvitation> findActive(@Param("familyId") UUID familyId, @Param("now") Instant now);

    /** Số lời mời còn hiệu lực. */
    @Query("""
            SELECT count(i) FROM FamilyInvitation i
            WHERE i.familyId = :familyId AND i.status = com.familyfinance.domain.enumtype.InvitationStatus.PENDING
              AND i.expiresAt > :now""")
    long countActive(@Param("familyId") UUID familyId, @Param("now") Instant now);

    /** Dùng lời mời: chỉ khi còn PENDING và chưa hết hạn (an toàn khi đồng thời, research R8). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE family_invitations SET status = 'USED', used_by = :userId, used_at = :now
            WHERE id = :id AND status = 'PENDING' AND expires_at > :now""", nativeQuery = true)
    int markUsed(@Param("id") UUID id, @Param("userId") UUID userId, @Param("now") Instant now);

    /** Thu hồi lời mời còn chờ; trả về 0 nếu không còn thu hồi được. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE family_invitations SET status = 'REVOKED', revoked_by = :by, revoked_at = :now
            WHERE id = :id AND status = 'PENDING' AND expires_at > :now""", nativeQuery = true)
    int markRevoked(@Param("id") UUID id, @Param("by") UUID by, @Param("now") Instant now);

    /** Chuyển lời mời quá hạn sang EXPIRED; trả (id, family_id, note, expires_at) để ghi nhật ký. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE family_invitations SET status = 'EXPIRED'
            WHERE status = 'PENDING' AND expires_at <= :now
            RETURNING id, family_id, note, expires_at""", nativeQuery = true)
    List<Object[]> expireDue(@Param("now") Instant now);
}
