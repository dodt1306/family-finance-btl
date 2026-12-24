package com.familyfinance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** Body của POST /api/transactions/{id}/adjust: sửa sai cho giao dịch thuộc kỳ đã khóa (US4). */
@Data
public class AdjustRequest {

    @NotBlank(message = "Điều chỉnh phải có lý do")
    private String reason;

    /** Tháng đang mở để ghi bút toán điều chỉnh. */
    @NotBlank(message = "Tháng ghi điều chỉnh là bắt buộc")
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Tháng ghi điều chỉnh phải có dạng YYYY-MM")
    private String closingMonth;

    /** Giá trị đúng (tùy chọn). Không có = chỉ đảo giao dịch gốc (tương đương hủy). */
    @Valid
    private TransactionRequest replacement;

    /** Khóa chống ghi trùng (tùy chọn). */
    private String requestId;

    /** Phiên bản của giao dịch gốc mà client đang xem (tùy chọn). */
    private Integer expectedVersion;
}
