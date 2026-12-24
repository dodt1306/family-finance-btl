package com.familyfinance.service.loan;

import java.time.LocalDate;

/** Một kỳ trả nợ tính ra (không lưu). beforeTracking = kỳ đã trả trước khi bắt đầu theo dõi. */
public record Installment(
        int installmentNo,
        LocalDate periodStart,
        LocalDate dueDate,
        int interestDays,
        long openingBalance,
        long principal,
        long interest,
        long closingBalance,
        boolean beforeTracking
) {
    /** Tổng phải trả của kỳ: gốc + lãi. */
    public long total() {
        return principal + interest;
    }
}
