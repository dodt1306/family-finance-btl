package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.domain.enumtype.TransactionType;
import lombok.Data;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Giao dịch trả về cho client. Cùng tên, kiểu và cách tuần tự hóa (kể cả trường null) với
 * entity Transaction mà các endpoint trả trước đây (constitution, nguyên tắc I và IV).
 */
@Data
public class TransactionResponse {
    private UUID id;
    private UUID familyId;
    private LocalDate date;
    private String closingMonth;
    private TransactionType type;
    private Long amount;
    private UUID accountFrom;
    private UUID accountTo;
    private OwnerType ownerType;
    private UUID fundId;
    private UUID liabilityId;
    private TransactionSource source;
    private UUID recurringItemId;
    private String note;
    private TransactionStatus status;
    private Integer version;
    private OffsetDateTime voidedAt;
    private UUID voidedBy;
    private UUID createdBy;
    private UUID updatedBy;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    /** Mới: giao dịch gốc được điều chỉnh (chỉ có ở giao dịch thay thế sinh từ điều chỉnh). */
    private UUID adjustsTransactionId;

    /**
     * 007: cảnh báo không chặn ghi (FUND_NEGATIVE: khoản chi làm quỹ âm). Chỉ có trong response của thao tác
     * ghi; vắng mặt (không tuần tự hóa) khi không có cảnh báo.
     */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private java.util.List<WarningDTO> warnings;
}
