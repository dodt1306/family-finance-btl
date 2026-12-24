package com.familyfinance.repository;

import com.familyfinance.domain.entity.LoanTermChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Truy vấn bảng loan_term_changes. */
public interface LoanTermChangeRepo extends JpaRepository<LoanTermChange, UUID> {

    /** Thay đổi điều khoản theo ngày hiệu lực. */
    List<LoanTermChange> findByLiabilityIdOrderByEffectiveDateAscCreatedAtAsc(UUID liabilityId);

    /** Ghi một thay đổi lãi suất / gốc mỗi kỳ. Chỉ LoanService gọi. */
    @Procedure(procedureName = "sp_record_loan_term_change")
    void record(@Param("p_family_id") UUID familyId,
                @Param("p_liability_id") UUID liabilityId,
                @Param("p_kind") String kind,
                @Param("p_value") BigDecimal value,
                @Param("p_effective_date") LocalDate effectiveDate,
                @Param("p_source") String source,
                @Param("p_reason") String reason,
                @Param("p_actor") UUID actor);
}
