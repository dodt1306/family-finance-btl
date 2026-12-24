package com.familyfinance.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Một dòng lịch sử khoản nợ. {@code amount} có dấu theo ảnh hưởng lên số còn lại:
 * biến động gốc giữ dấu của nó; trả nợ âm; đảo trả nợ (hủy / sửa / điều chỉnh) dương.
 */
@Data
public class LiabilityHistoryItemDTO {
    /** MOVEMENT (biến động số gốc) | PAYMENT (bút toán trả nợ) | TERM_CHANGE (004: đổi lãi suất / gốc mỗi kỳ). */
    private String source;
    /** Loại biến động (INITIAL_PRINCIPAL, ORDER_ATTACH, ...) hoặc kind bút toán (ORIGINAL, REVERSAL, ...). */
    private String kind;
    private long amount;
    private String effectiveMonth;
    private String closingMonth;
    private Integer orderId;
    private UUID transactionId;
    /** Nguồn biến động: MANUAL | AUTO_EMAIL | MIGRATION (chỉ với MOVEMENT). */
    private String origin;
    private String note;
    private UUID createdBy;
    private String createdByName;
    private OffsetDateTime createdAt;

    /* ===== Bổ sung (004): khoản vay có lịch ===== */
    /** PRINCIPAL | INTEREST | PREPAYMENT (chỉ với PAYMENT của khoản vay có lịch). */
    private String component;
    private Integer installmentNo;
    /** Phần lãi có dấu (dòng INTEREST; amount = 0 vì lãi không chạm số còn lại). */
    private Long interestAmount;
    /** TERM_CHANGE: giá trị mới (lãi suất %/năm hoặc gốc mỗi kỳ) và ngày áp dụng. */
    private BigDecimal termValue;
    private LocalDate effectiveDate;
}
