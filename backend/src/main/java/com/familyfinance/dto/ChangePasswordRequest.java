package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Yêu cầu đổi mật khẩu. */
@Data
public class ChangePasswordRequest {

    @NotBlank(message = "Mật khẩu cũ không được để trống")
    private String oldPassword;

    /** 010: quy tắc độ mạnh do PasswordPolicy kiểm tra (PASSWORD_TOO_WEAK, FR-003). */
    @NotBlank(message = "Mật khẩu mới không được để trống")
    private String newPassword;
}
