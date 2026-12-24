package com.familyfinance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin người dùng hiện tại (GET /api/auth/me) — 010 MeDTO. Giữ mọi trường cũ; familyId / familyName / role
 * vắng khi tài khoản chưa có gia đình.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserResponse {
    private UUID id;
    private String username;
    private String email;
    private UUID familyId;
    private String familyName;
    private String role;

    // 010
    private String displayName;
    private Instant familyJoinedAt;
    private boolean needsEmail;
    private boolean hasFamily;
}
