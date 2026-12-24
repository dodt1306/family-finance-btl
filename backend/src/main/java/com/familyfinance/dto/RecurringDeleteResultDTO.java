package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** result: DELETED (xóa hẳn) hoặc ARCHIVED (mục đã có giao dịch, chỉ lưu trữ). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecurringDeleteResultDTO {
    private String result;
}
