package com.familyfinance.domain.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Điều khoản khoản vay (004) — chỉ đọc từ Java; chỉ sp_create_loan_terms được chèn. */
@Entity
@Immutable
@Table(name = "loan_terms")
@Getter
public class LoanTerms {

    @Id
    private UUID liabilityId;

    private UUID familyId;

    private String contractNo;

    private String lender;

    private Long loanAmount;

    private LocalDate loanDate;

    private LocalDate maturityDate;

    private Short paymentDay;

    private String currency;

    /** Dư nợ khi bắt đầu theo dõi. */
    private Long trackingStartBalance;

    /** Kỳ đã trả gần nhất khi khai báo khoản vay đang trả dở; null với khoản vay mới. */
    private LocalDate trackingStartDueDate;

    private UUID createdBy;

    private OffsetDateTime createdAt;
}
