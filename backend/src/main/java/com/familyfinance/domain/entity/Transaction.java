package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.domain.enumtype.TransactionType;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Bản chiếu trạng thái hiện tại của một giao dịch logic (id ổn định).
 * Chỉ stored procedure sp_save_transaction / sp_delete_transaction được ghi bảng này;
 * lịch sử bất biến nằm ở ledger_entries / ledger_lines.
 */
@Entity
@Table(name = "transactions")
@Data
public class Transaction {

    @Id
    @GeneratedValue
    private UUID id;

    private UUID familyId;

    private LocalDate date;

    private String closingMonth; // YYYY-MM

    @Enumerated(EnumType.STRING)
    private TransactionType type; // INCOME | EXPENSE | TRANSFER

    private Long amount;

    private UUID accountFrom;

    private UUID accountTo;

    @Enumerated(EnumType.STRING)
    private OwnerType ownerType; // HUSBAND | WIFE | FAMILY

    private UUID fundId;

    private UUID liabilityId;

    @Enumerated(EnumType.STRING)
    private TransactionSource source; // MANUAL | RECURRING | MIGRATION | ADJUSTMENT

    private UUID recurringItemId;

    private String note;

    /* ===== Sổ cái (002-insert-only-ledger) ===== */

    @Enumerated(EnumType.STRING)
    private TransactionStatus status; // ACTIVE | VOIDED

    private Integer version;

    private OffsetDateTime voidedAt;

    private UUID voidedBy;

    private UUID createdBy;

    private UUID updatedBy;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;

    /** Giao dịch gốc (kỳ đã khóa) mà giao dịch thay thế này điều chỉnh; null với giao dịch thường. */
    private UUID adjustsTransactionId;
}
