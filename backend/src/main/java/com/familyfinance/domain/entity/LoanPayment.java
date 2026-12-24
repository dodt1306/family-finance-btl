package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.LoanPaymentComponent;
import com.familyfinance.domain.enumtype.PrepayMode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Liên kết giao dịch <-> kỳ trả nợ vay (004, chỉ ghi thêm qua sp_record_loan_payment). */
@Entity
@Immutable
@Table(name = "loan_payments")
@Getter
public class LoanPayment {

    @Id
    private UUID transactionId;

    private UUID liabilityId;

    private UUID familyId;

    /** Gốc và lãi của cùng một lần trả. */
    private UUID paymentGroup;

    @Enumerated(EnumType.STRING)
    private LoanPaymentComponent component;

    private Integer installmentNo;

    @Enumerated(EnumType.STRING)
    private PrepayMode prepayMode;

    private OffsetDateTime createdAt;
}
