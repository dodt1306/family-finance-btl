package com.familyfinance.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 010 contracts §B (FR-038): sửa tên hiển thị / email. Trường null = không đổi. Đổi email cần mật khẩu hiện tại.
 * Không có trường username (không đổi được).
 */
@Data
public class UpdateProfileRequest {

    @Pattern(regexp = "^\\s*\\S.{0,59}$", message = "Tên hiển thị gồm 1–60 ký tự")
    private String displayName;

    @Email(message = "Email không hợp lệ")
    @Size(max = 254, message = "Email quá dài")
    @Pattern(regexp = "^\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*$", message = "Email không hợp lệ")
    private String email;

    private String currentPassword;
}
