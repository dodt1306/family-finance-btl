package com.familyfinance.repository;

import com.familyfinance.domain.entity.LoanPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.query.Procedure;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng loan_payments. */
public interface LoanPaymentRepo extends JpaRepository<LoanPayment, UUID> {

    /** Mọi khoản trả của khoản vay. */
    List<LoanPayment> findByLiabilityId(UUID liabilityId);

    /** Gốc và lãi của cùng một lần trả. */
    List<LoanPayment> findByPaymentGroup(UUID paymentGroup);

    /** Khoản trả ứng với giao dịch. */
    Optional<LoanPayment> findByTransactionId(UUID transactionId);

    /** Khoản trả ứng với nhiều giao dịch. */
    List<LoanPayment> findByTransactionIdIn(Collection<UUID> transactionIds);

    /**
     * Liên kết một giao dịch với kỳ trả nợ vay. CHỈ TransactionService được gọi (cửa ghi duy nhất);
     * SingleWritePathTest kiểm tra điều này.
     */
    @Procedure(procedureName = "sp_record_loan_payment")
    void record(@Param("p_transaction_id") UUID transactionId,
                @Param("p_liability_id") UUID liabilityId,
                @Param("p_family_id") UUID familyId,
                @Param("p_payment_group") UUID paymentGroup,
                @Param("p_component") String component,
                @Param("p_installment_no") Integer installmentNo,
                @Param("p_prepay_mode") String prepayMode);

    /** "Trong đó lãi vay" của tháng (research R8). */
    @Query(value = "SELECT fn_loan_interest_month(:familyId, :month)", nativeQuery = true)
    Long interestOfMonth(@Param("familyId") UUID familyId, @Param("month") String month);

    /** Tổng lãi đã trả từ đầu của một khoản vay. */
    @Query(value = "SELECT fn_loan_interest_total(:liabilityId)", nativeQuery = true)
    Long interestTotal(@Param("liabilityId") UUID liabilityId);
}
