package com.familyfinance.repository;

import com.familyfinance.domain.entity.RecurringAmountPattern;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Truy vấn bảng recurring_amount_patterns. */
public interface RecurringAmountPatternRepo extends JpaRepository<RecurringAmountPattern, UUID> {

    /** Số tiền theo thứ tự trong chu kỳ. */
    List<RecurringAmountPattern> findByRecurringItemIdOrderByCycleIndex(UUID recurringItemId);

    /** Số tiền chu kỳ của nhiều khoản. */
    List<RecurringAmountPattern> findByRecurringItemIdIn(Collection<UUID> recurringItemIds);

    /** Xóa mẫu số tiền cũ trước khi ghi mẫu mới. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM RecurringAmountPattern p WHERE p.recurringItemId = :itemId")
    void deleteByRecurringItemId(@Param("itemId") UUID itemId);
}
