package com.familyfinance.service.loan;

import java.util.List;

/** Lịch trả: các kỳ + lãi cộng dồn đến hôm nay của kỳ đang chạy (FR-007). */
public record LoanSchedule(List<Installment> installments, long accruedInterest, int accruedDays) {
}
