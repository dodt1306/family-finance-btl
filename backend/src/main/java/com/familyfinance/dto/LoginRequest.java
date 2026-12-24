package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 010: trường username nhận cả tên đăng nhập lẫn email (giữ tên trường cũ, Nguyên tắc I). */
@Data
public class LoginRequest {

    @NotBlank(message = "Vui lòng nhập tên đăng nhập hoặc email")
    private String username;

    @NotBlank(message = "Vui lòng nhập mật khẩu")
    private String password;

    /** 010 FR-014: true = phiên 30 ngày; false / null = 24 giờ. */
    private Boolean rememberMe;
}
