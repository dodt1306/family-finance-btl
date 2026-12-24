package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Kết quả trả / sửa / trả trước nợ vay: nhóm + giao dịch gốc, giao dịch lãi (null nếu không có). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoanPaymentResultDTO {
    private UUID paymentGroup;
    private TransactionResponse principalTransaction;
    private TransactionResponse interestTransaction;
}
