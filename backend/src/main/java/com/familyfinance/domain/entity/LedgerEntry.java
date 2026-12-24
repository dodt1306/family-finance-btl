package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.LedgerEntryKind;
import com.familyfinance.domain.enumtype.OwnerType;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Bút toán sổ cái — chỉ đọc từ Java; chỉ stored procedure được chèn. */
@Entity
@Immutable
@Table(name = "ledger_entries")
@Getter
public class LedgerEntry {

    @Id
    private UUID id;

    private UUID familyId;

    private UUID transactionId;

    private Integer transactionVersion;

    @Enumerated(EnumType.STRING)
    private LedgerEntryKind kind;

    private UUID reversesEntryId;

    private UUID adjustsTransactionId;

    private String type; // INCOME | EXPENSE | TRANSFER | OPENING

    private LocalDate date;

    private String closingMonth;

    private Long amount;

    private UUID accountFrom;

    private UUID accountTo;

    private UUID fundId;

    private UUID liabilityId;

    private UUID recurringItemId;

    @Enumerated(EnumType.STRING)
    private OwnerType ownerType;

    private String source;

    private String note;

    private String reason;

    private String idempotencyKey;

    private UUID createdBy;

    private OffsetDateTime createdAt;
}
