package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** POST /api/liabilities: khoản nợ không lịch. Chỉ ghi số nợ, không ghi tiền vào tài khoản (FR-025). */
@Data
public class LiabilityCreateRequest {
    @NotBlank(message = "Tên khoản nợ là bắt buộc")
    @Size(max = 120, message = "Tên tối đa 120 ký tự")
    private String name;

    @NotNull(message = "Loại chủ nợ là bắt buộc")
    @Pattern(regexp = "BANK|PARENTS|PERSON", message = "Loại chủ nợ không hợp lệ")
    private String creditorType;

    /** 013: cho phép 0 (ví dụ khoản trả sau Shopee: tạo trước, gắn đơn hàng sau). */
    @NotNull(message = "Số tiền là bắt buộc")
    @PositiveOrZero(message = "Số tiền không được âm")
    private Long amount;

    @NotNull(message = "Ngày vay là bắt buộc")
    private LocalDate startDate;

    private LocalDate dueDate;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private String requestId;
}
