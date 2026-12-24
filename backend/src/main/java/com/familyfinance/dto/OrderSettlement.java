package com.familyfinance.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Kết quả phân bổ tiền trả nợ (tháng đã chốt) cho một đơn đang gắn khoản nợ (spec 006 FR-001).
 * Giá trị suy ra khi đọc, không lưu.
 *
 * @param attachedAmount số tiền của biến động ORDER_ATTACH hiện hành
 * @param attachedAt     thời điểm gắn hiện hành — khóa sắp xếp hàng đợi phân bổ
 * @param settledAmount  phần tiền trả phân bổ cho đơn, 0..attachedAmount
 * @param locked         settledAmount == attachedAmount
 * @param lockedMonth    YYYY-MM: tháng đã chốt làm đơn được trả đủ; null khi chưa khóa
 */
public record OrderSettlement(
        Integer orderId,
        UUID liabilityId,
        long attachedAmount,
        OffsetDateTime attachedAt,
        long settledAmount,
        boolean locked,
        String lockedMonth) {
}
