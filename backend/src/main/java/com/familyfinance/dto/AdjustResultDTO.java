package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Kết quả điều chỉnh: giao dịch gốc (đã hủy hiệu lực) và giao dịch thay thế (nếu có). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdjustResultDTO {
    private TransactionResponse original;
    private TransactionResponse replacement;
}
