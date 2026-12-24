package com.familyfinance.dto;

import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Một bút toán trong lịch sử của giao dịch (GET /api/transactions/{id}/history). */
@Data
public class LedgerEntryDTO {
    private UUID entryId;
    private String kind;
    private Integer version;
    private String closingMonth;
    private String type;
    private Long amount;
    private UUID accountFrom;
    private UUID accountTo;
    private String note;
    private String reason;
    private UUID createdBy;
    /** Tên đăng nhập của người ghi bút toán; null = tác vụ hệ thống / chuyển đổi (FR-005). */
    private String createdByName;
    private OffsetDateTime createdAt;
    private UUID reversesEntryId;
    private UUID transactionId;
    /** Giao dịch gốc của điều chỉnh; bằng transactionId ở bút toán hoàn tác điều chỉnh (012). */
    private UUID adjustsTransactionId;
}
