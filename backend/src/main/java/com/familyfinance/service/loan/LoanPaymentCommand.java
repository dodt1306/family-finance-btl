package com.familyfinance.service.loan;

import com.familyfinance.domain.enumtype.OwnerType;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Lệnh ghi một lần trả nợ vay (gốc + lãi của một kỳ) hoặc một lần trả trước (chỉ gốc,
 * installmentNo = null, interest = 0). Dùng ở cửa ghi TransactionService.
 */
public record LoanPaymentCommand(
        UUID liabilityId,
        String contractNo,
        Integer installmentNo,
        long principal,
        long interest,
        UUID accountFrom,
        UUID fundId,
        LocalDate date,
        String closingMonth,
        OwnerType ownerType,
        String note,
        String requestId
) {
}
