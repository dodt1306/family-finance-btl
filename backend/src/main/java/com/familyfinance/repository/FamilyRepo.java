package com.familyfinance.repository;

import com.familyfinance.domain.entity.Family;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng families. */
public interface FamilyRepo extends JpaRepository<Family, UUID> {

    /** Khóa hàng gia đình trước mọi thao tác đổi tư cách thành viên (research R9). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Family f WHERE f.id = :id")
    Optional<Family> lockById(@Param("id") UUID id);

    /** Gia đình đã tạo bởi cùng một yêu cầu (chống tạo trùng). */
    Optional<Family> findByCreateRequestId(UUID requestId);

    /** Gia đình đã có dữ liệu tài chính chưa. */
    @Query(value = "SELECT fn_family_has_financial_data(:id)", nativeQuery = true)
    boolean hasFinancialData(@Param("id") UUID familyId);

    /** Giải tán gia đình trống; lỗi FAMILY_LAST_MEMBER_HAS_DATA / FAMILY_NOT_EMPTY từ hàm SQL. */
    @Query(value = "SELECT CAST(fn_dissolve_empty_family(:id) AS text)", nativeQuery = true)
    String dissolve(@Param("id") UUID familyId);
}
