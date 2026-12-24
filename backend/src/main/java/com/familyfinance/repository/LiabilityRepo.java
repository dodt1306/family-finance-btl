package com.familyfinance.repository;

import com.familyfinance.domain.entity.Liability;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Chỉ đọc khoản nợ. Không có lời gọi save(): khoản nợ được tạo qua sp_create_liability, số gốc /
 * số còn lại / trạng thái là giá trị tính ra (spec 003 FR-004, research R3).
 */
public interface LiabilityRepo extends JpaRepository<Liability, UUID> {

    /** Các khoản nợ của gia đình. */
    List<Liability> findByFamilyId(UUID familyId);

    /**
     * Khóa hàng khoản nợ trong transaction hiện tại (chỉ đọc, không ghi): hai lần gỡ đơn đồng thời
     * không cùng tính trạng thái khóa trên một ảnh chụp (spec 006 research R4).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Liability l where l.id = :id")
    Optional<Liability> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Tạo khoản nợ + biến động INITIAL_PRINCIPAL (003 sp_create_liability). CHỈ TransactionService
     * được gọi (cửa ghi duy nhất); SingleWritePathTest kiểm tra điều này.
     */
    @Procedure(procedureName = "sp_create_liability")
    void create(@Param("p_id") UUID id,
                @Param("p_family_id") UUID familyId,
                @Param("p_name") String name,
                @Param("p_creditor_type") String creditorType,
                @Param("p_principal") Long principal,
                @Param("p_start_date") java.time.LocalDate startDate,
                @Param("p_note") String note,
                @Param("p_actor") UUID actor);

    /** Mỗi dòng: id, số gốc, số còn lại — tính từ biến động nợ và sổ cái (không đọc cache). */
    @Query(value = """
            SELECT id, fn_liability_principal(id), fn_liability_remaining(id)
            FROM liabilities
            WHERE id IN (:ids)
            """, nativeQuery = true)
    List<Object[]> derivedAmounts(@Param("ids") Collection<UUID> ids);

    /** 007: tổng dư nợ hiện tại của gia đình (tính từ sổ cái + biến động, không đọc cache). */
    @Query(value = "SELECT coalesce(sum(fn_liability_remaining(id)), 0) FROM liabilities WHERE family_id = :familyId",
            nativeQuery = true)
    long totalRemaining(@Param("familyId") UUID familyId);

    /**
     * 007: sửa thông tin chung (tên, ghi chú, ngày hẹn trả) với kiểm tra phiên bản. Không đụng các cột cache
     * (số gốc / còn lại / trạng thái). Trả 0 khi phiên bản lệch hoặc khoản nợ không thuộc gia đình.
     * Không dùng save(): SingleWritePathTest cấm lưu khoản nợ qua JPA.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE liabilities SET name = :name, note = :note, end_date = :dueDate, version = version + 1
            WHERE id = :id AND family_id = :familyId AND version = :version
            """, nativeQuery = true)
    int updateInfo(@Param("id") UUID id, @Param("familyId") UUID familyId, @Param("name") String name,
                   @Param("note") String note, @Param("dueDate") java.time.LocalDate dueDate,
                   @Param("version") int version);

    /** 007: đơn vị cho vay nằm trong loan_terms (trg_loan_terms_guard cho phép sửa cột này). */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE loan_terms SET lender = :lender WHERE liability_id = :id AND family_id = :familyId",
            nativeQuery = true)
    int updateLender(@Param("id") UUID id, @Param("familyId") UUID familyId, @Param("lender") String lender);

    /** Tiến độ trả nợ theo tháng: month, paid, remaining (cuối tháng). */
    @Query(value = "SELECT month, paid, remaining FROM fn_liability_progress(:id, :from, :to)", nativeQuery = true)
    List<Object[]> progress(@Param("id") UUID liabilityId, @Param("from") String from, @Param("to") String to);

    /** Đối soát khoản nợ của gia đình: liability_id, name, cached_remaining, ledger_remaining, diff. */
    @Query(value = """
            SELECT liability_id, name, cached_remaining, ledger_remaining, diff
            FROM v_liability_reconciliation
            WHERE family_id = :familyId
            ORDER BY name
            """, nativeQuery = true)
    List<Object[]> reconciliation(@Param("familyId") UUID familyId);
}
