package com.familyfinance.service.loan;

import com.familyfinance.domain.enumtype.LoanTermChangeKind;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Một thay đổi điều khoản có hiệu lực từ effectiveDate (lãi suất %/năm hoặc gốc mỗi kỳ VND). */
public record TermChange(LoanTermChangeKind kind, BigDecimal value, LocalDate effectiveDate) {
}
