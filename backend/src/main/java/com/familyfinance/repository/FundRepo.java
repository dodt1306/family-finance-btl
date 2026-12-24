package com.familyfinance.repository;

import com.familyfinance.domain.entity.Fund;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng funds. */
public interface FundRepo extends JpaRepository<Fund, UUID> {

    /** Mọi quỹ của gia đình. */
    List<Fund> findByFamilyId(UUID familyId);

    /** Các quỹ đang mở. */
    List<Fund> findByFamilyIdAndClosedAtIsNull(UUID familyId);

    /** Quỹ theo mã, chỉ khi thuộc gia đình. */
    Optional<Fund> findByIdAndFamilyId(UUID id, UUID familyId);

    /** Số dư thực từng quỹ của gia đình: fund_id, fn_fund_balance. */
    @Query(value = "SELECT id, fn_fund_balance(id) FROM funds WHERE family_id = :familyId", nativeQuery = true)
    List<Object[]> balances(@Param("familyId") UUID familyId);

    /** Số dư của quỹ. */
    @Query(value = "SELECT fn_fund_balance(:id)", nativeQuery = true)
    long balance(@Param("id") UUID fundId);

    /** Phần tiền của tài khoản chưa chia vào quỹ nào. */
    @Query(value = "SELECT fn_fund_unallocated(:accountId)", nativeQuery = true)
    long unallocated(@Param("accountId") UUID accountId);

    /** Chi hiệu lực gắn quỹ trong tháng (đảo mang dấu âm): fund_id, amount. */
    @Query(value = """
            SELECT le.fund_id,
                   coalesce(sum(CASE WHEN le.reverses_entry_id IS NOT NULL THEN -le.amount ELSE le.amount END), 0)
            FROM ledger_entries le
            WHERE le.family_id = :familyId AND le.closing_month = :month AND le.type = 'EXPENSE'
              AND le.fund_id IS NOT NULL AND le.kind <> 'OPENING'
            GROUP BY le.fund_id
            """, nativeQuery = true)
    List<Object[]> monthSpent(@Param("familyId") UUID familyId, @Param("month") String month);

    /** Tên đã được quỹ đang mở khác trong tài khoản dùng chưa. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM funds WHERE account_id = :accountId AND closed_at IS NULL
                           AND lower(name) = lower(btrim(:name)) AND id <> :excludeId)
            """, nativeQuery = true)
    boolean openNameTaken(@Param("accountId") UUID accountId, @Param("name") String name,
                          @Param("excludeId") UUID excludeId);

    /** Các khoản định kỳ đang dùng quỹ. */
    @Query(value = "SELECT name FROM recurring_items WHERE archived_at IS NULL AND fund_id = :id ORDER BY name",
            nativeQuery = true)
    List<String> activeRecurringNames(@Param("id") UUID fundId);

    /** Quỹ đã từng được dùng (bút toán, phân bổ, khoản cố định, giao dịch) thì không xóa hẳn được. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM ledger_entries WHERE fund_id = :id)
                OR EXISTS (SELECT 1 FROM fund_movements WHERE from_fund_id = :id OR to_fund_id = :id)
                OR EXISTS (SELECT 1 FROM recurring_items WHERE fund_id = :id)
                OR EXISTS (SELECT 1 FROM transactions WHERE fund_id = :id)
            """, nativeQuery = true)
    boolean isReferenced(@Param("id") UUID fundId);
}
