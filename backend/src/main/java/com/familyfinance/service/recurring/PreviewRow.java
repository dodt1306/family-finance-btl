package com.familyfinance.service.recurring;

/** Một dòng xem trước: tháng (YYYY-MM), số tiền, vị trí trong chu kỳ (1 với FIXED). */
public record PreviewRow(String month, long amount, int cycleIndex) {
}
