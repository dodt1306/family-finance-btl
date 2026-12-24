package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** PUT /api/liabilities/{id}: chỉ thông tin chung; không đổi số tiền, lịch trả, lịch sử (FR-026). */
@Data
public class LiabilityUpdateRequest {
    @NotBlank(message = "Tên khoản nợ là bắt buộc")
    @Size(max = 120, message = "Tên tối đa 120 ký tự")
    private String name;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private LocalDate dueDate;

    @Size(max = 120, message = "Đơn vị cho vay tối đa 120 ký tự")
    private String lender;

    @NotNull(message = "Thiếu phiên bản dữ liệu")
    private Integer version;
}
