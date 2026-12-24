package com.familyfinance.service.loan;

import java.time.LocalDate;

/**
 * Biến động dư nợ ngoài lịch tại một ngày: trả trước gốc (amount dương làm giảm dư nợ) hoặc điều chỉnh
 * tay (MANUAL_ADJUST tăng dư nợ thì amount âm).
 */
public record PrincipalPayment(LocalDate date, long amount) {
}
