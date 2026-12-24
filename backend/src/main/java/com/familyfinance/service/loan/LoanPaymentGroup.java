package com.familyfinance.service.loan;

import com.familyfinance.domain.entity.Transaction;

import java.util.UUID;

/** Kết quả ghi một lần trả nợ vay: nhóm + giao dịch gốc / lãi (null nếu không có phần đó). */
public record LoanPaymentGroup(UUID paymentGroup, Transaction principalTransaction, Transaction interestTransaction,
                               boolean created) {
}
