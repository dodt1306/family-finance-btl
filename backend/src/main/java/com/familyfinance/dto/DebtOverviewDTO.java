package com.familyfinance.dto;

import lombok.Data;

import java.util.List;

/** GET /api/liabilities/overview: màn hình quản lý nợ (US3, FR-014). */
@Data
public class DebtOverviewDTO {
    private String month;
    private long totalRemaining;
    /** Σ số còn phải trả của kỳ hiện tại (đến hạn trong tháng hoặc quá hạn) của các khoản vay có lịch. */
    private long totalDueThisMonth;
    private List<DebtOverviewItemDTO> items;

    /* 007: trường mới (chỉ thêm, Nguyên tắc I). */
    private long interestPaidTotal;
    /** Σ đã trả của các kỳ đến hạn trong tháng (khoản có lịch) + trả nợ trong tháng (khoản không lịch). */
    private long paidThisMonth;
    /** Số kỳ quá hạn chưa trả (kỳ của khoản có lịch + khoản không lịch quá hẹn trả). */
    private int overdueCount;
    /** Kỳ quá hạn trước, rồi các kỳ đến hạn trong 30 ngày tới (research R10). */
    private List<UpcomingInstallmentDTO> upcoming;
}
