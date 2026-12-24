package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/**
 * Một điều chỉnh kỳ trước đang hiệu lực (GET /api/transactions/adjustments?month=): giao dịch gốc của tháng đã
 * chốt, lý do, giao dịch thay thế (nếu có) và có hoàn tác được không (012).
 */
@Data
public class AdjustmentItemDTO {
    private UUID originalId;
    private String originalMonth;
    private String originalDate;
    private String type;
    private Long amount;
    private String note;
    private Integer originalVersion;

    /** Tháng ghi bút toán điều chỉnh. */
    private String adjustmentMonth;
    private String reason;
    private String adjustedAt;
    private UUID adjustedBy;
    private String adjustedByName;

    /** Giao dịch thay thế còn hiệu lực; null = điều chỉnh chỉ hủy giao dịch gốc. */
    private UUID replacementId;
    private Long replacementAmount;
    private String replacementNote;
    private String replacementMonth;
    private String replacementDate;

    /** Các tháng liên quan còn mở nên hoàn tác được. */
    private boolean undoable;
}
