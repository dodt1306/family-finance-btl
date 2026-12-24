package com.familyfinance.common;

import lombok.Getter;

/** Lỗi nghiệp vụ có mã ổn định, được GlobalExceptionHandler chuyển thành ApiResponse.error(code, message). */
@Getter
public class BusinessException extends RuntimeException {

    private final String code;

    /** Dữ liệu kèm lỗi (tùy chọn), trả trong trường data của ApiResponse — ví dụ chênh lệch cần xác nhận. */
    private final transient Object details;

    /** Lỗi nghiệp vụ chỉ có mã và thông báo. */
    public BusinessException(String code, String message) {
        this(code, message, null);
    }

    /** Lỗi nghiệp vụ kèm dữ liệu chi tiết để giao diện hiển thị (trường data của phản hồi lỗi). */
    public BusinessException(String code, String message, Object details) {
        super(message);
        this.code = code;
        this.details = details;
    }
}
