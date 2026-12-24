package com.familyfinance.dto;

import lombok.Data;

import java.util.List;

/** GET /api/months/{month}/closing/preview — chỉ đọc, không ghi gì (spec US3 AS1). */
@Data
public class ClosingPreviewDTO {
    private String month;
    /** OPEN | CLOSED (CLOSED = tháng đã khóa, spec FR-016). */
    private String periodStatus;
    private boolean canClose;
    /** MONTH_ALREADY_CLOSED | PREV_MONTH_NOT_CLOSED, null khi chốt được. */
    private String blockingReason;
    /** Tháng chốt muộn nhất của gia đình (null nếu chưa chốt tháng nào) — giúp UI chỉ tháng cần chốt kế tiếp. */
    private String latestClosedMonth;
    private Long carryIn;
    private Long totalIncome;
    private Long totalExpense;
    private Long totalAllocation;
    private Long totalWithdrawal;
    private Long adjustmentNet;
    /** Kết quả có dấu: dương = dư, âm = thiếu; được chuyển nguyên vẹn sang tháng sau. */
    private Long result;
    private List<ClosingAccountBalanceDTO> accounts;
}
