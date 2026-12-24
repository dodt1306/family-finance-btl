package com.familyfinance.dto;

/**
 * Tổng hợp tiền vào / tiền ra của một tháng (fn_month_summary).
 * spendable = carryIn + income - expense - allocation + withdrawal + adjustmentNet
 */
public record MonthSummaryDTO(
        long carryIn,
        long income,
        long expense,
        long allocation,
        long withdrawal,
        long adjustmentNet,
        long spendable,
        String periodStatus
) {
}
