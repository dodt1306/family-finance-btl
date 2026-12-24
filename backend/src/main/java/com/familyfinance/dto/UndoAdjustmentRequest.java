package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Body của POST /api/transactions/{id}/adjust/undo: hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc (012). */
@Data
public class UndoAdjustmentRequest {

    @NotBlank(message = "Hoàn tác điều chỉnh phải có lý do")
    private String reason;

    /** Khóa chống ghi trùng (tùy chọn). */
    private String requestId;

    /** Phiên bản của giao dịch gốc mà client đang xem (tùy chọn). */
    private Integer expectedVersion;
}
