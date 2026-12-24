package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Chênh lệch dư nợ khai báo / ngân hàng so với hệ thống. Trả về khi đối chiếu, và kèm lỗi
 * ADJUSTMENT_CONFIRM_REQUIRED (trường data) để UI hỏi xác nhận.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReconcileResultDTO {
    private long systemBalance;
    private long bankBalance;
    /** bankBalance - systemBalance. */
    private long difference;
    /** true khi đã ghi điều chỉnh MANUAL_ADJUST. */
    private boolean adjusted;
}
