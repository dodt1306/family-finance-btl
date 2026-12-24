package com.familyfinance.repository;

import com.familyfinance.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng users. */
public interface UserRepo extends JpaRepository<User, UUID> {

    /** 010 data-model §9: thành viên hiện tại hoặc người đã rời / bị xóa khỏi gia đình này. */
    String IN_FAMILY_OR_DEPARTED = """
            (u.family_id = :familyId
             OR EXISTS (SELECT 1 FROM family_activities a
                        WHERE a.family_id = :familyId AND a.target_user_id = u.id
                          AND a.type IN ('MEMBER_LEFT', 'MEMBER_REMOVED')))""";

    /**
     * id -> username của người dùng thuộc (hoặc từng thuộc) gia đình đã cho, để hiển thị người thực hiện trong lịch sử.
     * 010: gồm cả người đã rời, để tên không biến mất khỏi lịch sử (FR-029).
     */
    @Query(value = "SELECT u.id, u.username FROM users u WHERE u.id IN (:ids) AND " + IN_FAMILY_OR_DEPARTED,
            nativeQuery = true)
    List<Object[]> findNamesInFamily(@Param("familyId") UUID familyId, @Param("ids") Collection<UUID> ids);

    /** Bảng tra mã người dùng sang tên đăng nhập trong gia đình. */
    default Map<UUID, String> usernamesInFamily(UUID familyId, Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return names;
        }
        for (Object[] row : findNamesInFamily(familyId, ids)) {
            names.put((UUID) row[0], (String) row[1]);
        }
        return names;
    }

    /** 010: tên hiển thị kèm cờ còn là thành viên hay không (formerMember = !currentMember). */
    interface UserDisplayRef {
        UUID getId();

        String getUsername();

        String getDisplayName();

        Boolean getCurrentMember();
    }

    /** Tên hiển thị của người đang hoặc từng thuộc gia đình. */
    @Query(value = """
            SELECT u.id AS id, u.username AS username, u.display_name AS displayName,
                   coalesce(u.family_id = :familyId, false) AS currentMember
            FROM users u WHERE u.id IN (:ids) AND """ + IN_FAMILY_OR_DEPARTED, nativeQuery = true)
    List<UserDisplayRef> findDisplayRefsInFamily(@Param("familyId") UUID familyId, @Param("ids") Collection<UUID> ids);

    /** Bảng tra tên hiển thị theo mã người dùng. */
    default Map<UUID, UserDisplayRef> displayRefsInFamily(UUID familyId, Collection<UUID> ids) {
        Map<UUID, UserDisplayRef> refs = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return refs;
        }
        for (UserDisplayRef r : findDisplayRefsInFamily(familyId, ids)) {
            refs.put(r.getId(), r);
        }
        return refs;
    }

    /* ---------------- 010: tìm không phân biệt hoa thường (research R4) ---------------- */

    /** Tìm theo tên đăng nhập (tham số đã viết thường). */
    @Query(value = "SELECT * FROM users WHERE lower(username) = :username", nativeQuery = true)
    Optional<User> findByUsernameLower(@Param("username") String lowered);

    /** Tìm theo email (tham số đã viết thường). */
    @Query(value = "SELECT * FROM users WHERE lower(email) = :email", nativeQuery = true)
    Optional<User> findByEmailLower(@Param("email") String lowered);

    /** Tên đăng nhập đã có người dùng chưa. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM users WHERE lower(username) = :username)", nativeQuery = true)
    boolean existsByUsernameLower(@Param("username") String lowered);

    /** Email đã có người dùng chưa. */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM users WHERE lower(email) = :email)", nativeQuery = true)
    boolean existsByEmailLower(@Param("email") String lowered);

    /** Người dùng đã tạo bởi cùng một yêu cầu đăng ký. */
    Optional<User> findByRegistrationRequestId(UUID requestId);

    /** Số thành viên của gia đình. */
    long countByFamily_Id(UUID familyId);

    /** Số thành viên theo vai trò. */
    long countByFamily_IdAndRole(UUID familyId, String role);

    /** Thành viên xếp theo vai trò rồi ngày tham gia. */
    List<User> findByFamily_IdOrderByRoleAscFamilyJoinedAtAsc(UUID familyId);

    /** Vào gia đình chỉ khi đang chưa có gia đình (an toàn khi đồng thời, research R8). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE users SET family_id = :familyId, role = :role, family_joined_at = :at, updated_at = now()
            WHERE id = :userId AND family_id IS NULL""", nativeQuery = true)
    int joinFamily(@Param("userId") UUID userId, @Param("familyId") UUID familyId,
                   @Param("role") String role, @Param("at") Instant at);

    /** Rời / bị xóa khỏi gia đình. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE users SET family_id = NULL, role = NULL, family_joined_at = NULL, updated_at = now()
            WHERE id = :userId AND family_id = :familyId""", nativeQuery = true)
    int leaveFamily(@Param("userId") UUID userId, @Param("familyId") UUID familyId);

    /** Đổi vai trò trong gia đình; trả về số dòng đã sửa. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE users SET role = :role, updated_at = now()
            WHERE id = :userId AND family_id = :familyId""", nativeQuery = true)
    int changeRole(@Param("userId") UUID userId, @Param("familyId") UUID familyId, @Param("role") String role);
}
