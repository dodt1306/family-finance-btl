package com.familyfinance.repository;

import com.familyfinance.domain.entity.FamilyActivity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Truy vấn bảng family_activities. */
public interface FamilyActivityRepo extends JpaRepository<FamilyActivity, Long> {

    /** Phân trang theo con trỏ: mới nhất trước, before = id của mục cuối trang trước (null = trang đầu). */
    @Query("""
            SELECT a FROM FamilyActivity a
            WHERE a.familyId = :familyId AND (:before IS NULL OR a.id < :before)
            ORDER BY a.id DESC""")
    List<FamilyActivity> page(@Param("familyId") UUID familyId, @Param("before") Long before, Pageable pageable);
}
