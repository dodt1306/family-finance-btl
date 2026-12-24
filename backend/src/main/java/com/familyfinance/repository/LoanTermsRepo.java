package com.familyfinance.repository;

import com.familyfinance.domain.entity.LoanTerms;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng loan_terms. */
public interface LoanTermsRepo extends JpaRepository<LoanTerms, UUID> {

    /** Điều khoản vay của khoản nợ thuộc gia đình. */
    Optional<LoanTerms> findByLiabilityIdAndFamilyId(UUID liabilityId, UUID familyId);

    /** Mọi hợp đồng vay của gia đình. */
    List<LoanTerms> findByFamilyId(UUID familyId);

    /** Ghi điều khoản + 2 dòng thay đổi INITIAL. Chỉ LoanService gọi. */
    @Procedure(procedureName = "sp_create_loan_terms")
    void create(@Param("p_family_id") UUID familyId,
                @Param("p_liability_id") UUID liabilityId,
                @Param("p_contract_no") String contractNo,
                @Param("p_lender") String lender,
                @Param("p_loan_amount") Long loanAmount,
                @Param("p_loan_date") LocalDate loanDate,
                @Param("p_maturity_date") LocalDate maturityDate,
                @Param("p_payment_day") Integer paymentDay,
                @Param("p_annual_rate") BigDecimal annualRate,
                @Param("p_installment_principal") Long installmentPrincipal,
                @Param("p_tracking_balance") Long trackingBalance,
                @Param("p_tracking_due_date") LocalDate trackingDueDate,
                @Param("p_actor") UUID actor);
}
