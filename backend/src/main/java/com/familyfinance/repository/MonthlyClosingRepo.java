package com.familyfinance.repository;

import com.familyfinance.domain.entity.MonthlyClosing;
import com.familyfinance.domain.enumtype.ClosingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng monthly_closing. */
public interface MonthlyClosingRepo extends JpaRepository<MonthlyClosing, UUID> {

    /** Bản chốt hiệu lực (tối đa một / tháng, spec FR-014). */
    Optional<MonthlyClosing> findByFamilyIdAndMonthAndStatus(UUID familyId, String month, ClosingStatus status);

    /** Các bản chốt đã bị thay thế khi mở lại, mới nhất trước. */
    List<MonthlyClosing> findByFamilyIdAndMonthAndStatusOrderBySupersededAtDesc(
            UUID familyId, String month, ClosingStatus status);

    /** Chốt tháng: ảnh chụp bất biến + khóa kỳ (research R7). */
    @Procedure(procedureName = "sp_close_month")
    void closeMonth(@Param("p_family_id") UUID familyId,
                    @Param("p_month") String month,
                    @Param("p_actor") UUID actor);

    /** Mở lại tháng chốt muộn nhất, lý do bắt buộc (spec FR-018). */
    @Procedure(procedureName = "sp_reopen_month")
    void reopenMonth(@Param("p_family_id") UUID familyId,
                     @Param("p_month") String month,
                     @Param("p_actor") UUID actor,
                     @Param("p_reason") String reason);

    /** Số dư đầu kỳ / phát sinh / cuối kỳ từng tài khoản của tháng (chỉ đọc). */
    @Query(value = """
            SELECT b.account_id      AS "accountId",
                   b.account_name    AS "accountName",
                   b.account_type    AS "accountType",
                   b.opening_balance AS "openingBalance",
                   b.total_increase  AS "totalIncrease",
                   b.total_decrease  AS "totalDecrease",
                   b.closing_balance AS "closingBalance"
            FROM fn_month_account_balances(:familyId, :month) b
            """, nativeQuery = true)
    List<AccountBalanceRow> monthAccountBalances(@Param("familyId") UUID familyId, @Param("month") String month);

    /** Lý do không chốt được (MONTH_ALREADY_CLOSED / PREV_MONTH_NOT_CLOSED), null nếu chốt được. Chỉ đọc. */
    @Query(value = "SELECT fn_close_blocker(:familyId, :month)", nativeQuery = true)
    String closeBlocker(@Param("familyId") UUID familyId, @Param("month") String month);
}
