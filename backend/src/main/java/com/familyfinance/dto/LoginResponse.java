package com.familyfinance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Kết quả đăng nhập / đăng ký (010 contracts §B). Giữ mọi trường cũ; thêm id, email, displayName và user (MeDTO).
 * expiresIn = số giây tới khi phiên hết hạn.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LoginResponse {
    private String token;
    private String tokenType;
    private String username;
    private UUID familyId;
    private String familyName;
    private String role;
    private long expiresIn;

    // 010
    private UUID id;
    private String email;
    private String displayName;
    private UserResponse user;
}
