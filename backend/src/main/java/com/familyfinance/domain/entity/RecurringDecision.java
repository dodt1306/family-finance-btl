package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.DecisionStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Quyết định của người dùng với gợi ý (mục, tháng): ACCEPTED (kèm giao dịch) hoặc SKIPPED. Spec 005. */
@Entity
@Table(name = "recurring_decisions")
@IdClass(RecurringDecision.Key.class)
@Getter
@Setter
public class RecurringDecision {

    @Id
    private UUID recurringItemId;

    @Id
    private String month;

    private UUID familyId;

    @Enumerated(EnumType.STRING)
    private DecisionStatus status;

    private UUID transactionId;

    @Version
    private Integer version;

    private UUID decidedBy;

    private OffsetDateTime decidedAt;

    /** Khóa chính ghép: khoản định kỳ + tháng. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private UUID recurringItemId;
        private String month;
    }
}
