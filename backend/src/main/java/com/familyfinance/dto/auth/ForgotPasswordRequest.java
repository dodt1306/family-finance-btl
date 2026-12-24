package com.familyfinance.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 010 contracts §B: yêu cầu liên kết đặt lại mật khẩu (FR-035). appOrigin = địa chỉ ứng dụng đang mở. */
@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "Vui lòng nhập email")
    @Email(message = "Email không hợp lệ")
    @Size(max = 254, message = "Email quá dài")
    private String email;

    private String appOrigin;
}
