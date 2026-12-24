package com.familyfinance.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 010 contracts §B: đặt mật khẩu mới bằng token trong thư. */
@Data
public class ResetPasswordRequest {

    @NotBlank(message = "Liên kết không hợp lệ")
    private String token;

    @NotBlank(message = "Vui lòng nhập mật khẩu mới")
    private String newPassword;
}
