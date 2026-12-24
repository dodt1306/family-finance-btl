package com.familyfinance.repository;

import com.familyfinance.domain.entity.AccountingPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

/** Truy vấn bảng accounting_periods. */
public interface AccountingPeriodRepo extends JpaRepository<AccountingPeriod, AccountingPeriod.Key> {

    /** CLOSED nếu tháng đã khóa (<= tháng chốt muộn nhất, spec FR-016), ngược lại OPEN. Chỉ đọc. */
    @Query(value = "SELECT CASE WHEN fn_period_locked(:familyId, :month) THEN 'CLOSED' ELSE 'OPEN' END",
            nativeQuery = true)
    String periodStatus(@Param("familyId") UUID familyId, @Param("month") String month);

    /** Tháng chốt muộn nhất của gia đình, null nếu chưa chốt tháng nào. */
    @Query(value = "SELECT fn_latest_closed_month(:familyId)", nativeQuery = true)
    String latestClosedMonth(@Param("familyId") UUID familyId);
}
