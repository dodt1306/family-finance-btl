package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.LoanTermChangeKind;
import com.familyfinance.domain.enumtype.TermChangeSource;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Lãi suất / gốc mỗi kỳ có hiệu lực từ một ngày (004, chỉ ghi thêm qua sp_record_loan_term_change). */
@Entity
@Immutable
@Table(name = "loan_term_changes")
@Getter
public class LoanTermChange {

    @Id
    private UUID id;

    private UUID liabilityId;

    @Enumerated(EnumType.STRING)
    private LoanTermChangeKind kind;

    private BigDecimal value;

    private LocalDate effectiveDate;

    @Enumerated(EnumType.STRING)
    private TermChangeSource source;

    private String reason;

    private UUID createdBy;

    private OffsetDateTime createdAt;
}
