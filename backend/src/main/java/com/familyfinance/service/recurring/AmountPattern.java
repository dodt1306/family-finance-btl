package com.familyfinance.service.recurring;

import com.familyfinance.domain.enumtype.RecurringPatternType;

import java.time.YearMonth;
import java.util.List;

/**
 * Phần số tiền của một mục cố định.
 *
 * @param start        CYCLIC: tháng ứng với vị trí 1 của chu kỳ; FIXED: tháng bắt đầu có số tiền.
 * @param cycleAmounts CYCLIC: số tiền theo thứ tự vị trí 1..N; FIXED: rỗng.
 */
public record AmountPattern(RecurringPatternType type, Long fixedAmount, YearMonth start, List<Long> cycleAmounts) {

    public AmountPattern {
        cycleAmounts = cycleAmounts == null ? List.of() : cycleAmounts;
    }
}
