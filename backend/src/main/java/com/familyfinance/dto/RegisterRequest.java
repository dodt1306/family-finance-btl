package com.familyfinance.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

/**
 * Đăng ký tài khoản (010 contracts §B, data-model §12). familyId giữ trường để tương thích nhưng bị từ chối nếu
 * khác null (FAMILY_JOIN_REQUIRES_INVITATION, FR-010): chỉ vào gia đình được bằng lời mời.
 */
@Data
public class RegisterRequest {

    @NotBlank(message = "Vui lòng nhập tên hiển thị")
    @Size(max = 60, message = "Tên hiển thị tối đa 60 ký tự")
    private String displayName;

    @NotBlank(message = "Vui lòng nhập tên đăng nhập")
    @Pattern(regexp = "^\\s*[A-Za-z0-9._]{3,30}\\s*$",
            message = "Tên đăng nhập 3–30 ký tự: chữ cái không dấu, số, dấu chấm, gạch dưới")
    private String username;

    @NotBlank(message = "Vui lòng nhập email")
    @Email(message = "Email không hợp lệ")
    @Size(max = 254, message = "Email quá dài")
    @Pattern(regexp = "^\\s*[^\\s@]+@[^\\s@]+\\.[^\\s@]+\\s*$", message = "Email không hợp lệ")
    private String email;

    @NotBlank(message = "Vui lòng nhập mật khẩu")
    private String password;

    /** Không còn dùng: có giá trị thì bị từ chối. */
    private UUID familyId;

    /** Mã mời (tùy chọn): đăng ký xong vào thẳng gia đình (US3). */
    private String invitationCode;

    private Boolean rememberMe;

    /** Chống tạo trùng khi gửi lại (FR-005). */
    private UUID requestId;
}
