package com.familyfinance.repository;

import com.familyfinance.domain.entity.RecurringItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng recurring_items. */
public interface RecurringRepo extends JpaRepository<RecurringItem, UUID> {

    /** Các khoản định kỳ chưa lưu trữ. */
    List<RecurringItem> findByFamilyIdAndArchivedAtIsNull(UUID familyId);

    /** Mọi khoản định kỳ, gồm cả đã lưu trữ. */
    List<RecurringItem> findByFamilyId(UUID familyId);

    /** Khoản định kỳ theo mã, chỉ khi thuộc gia đình. */
    Optional<RecurringItem> findByIdAndFamilyId(UUID id, UUID familyId);
}
