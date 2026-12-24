package com.familyfinance.service.recurring;

import java.time.YearMonth;

/** Dữ liệu của mục cần cho SuggestionPlanner (không phụ thuộc JPA). */
public record PlannerItem(AmountPattern pattern, int suggestionDay, YearMonth firstSuggestionMonth,
                          boolean active, boolean archived) {
}
