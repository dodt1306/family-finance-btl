package com.familyfinance.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 010 research R3, R13: đã đăng nhập nhưng chưa có gia đình → 403 FAMILY_REQUIRED (frontend chuyển về "Bắt đầu");
 * trường hợp khác → 403 FORBIDDEN.
 */
@Component
@RequiredArgsConstructor
public class ApiAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    /** Trả 403: FAMILY_REQUIRED nếu người dùng chưa có gia đình, ngược lại là thiếu quyền. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails d && !d.hasFamily()) {
            ApiAuthenticationEntryPoint.write(response, HttpServletResponse.SC_FORBIDDEN,
                    "FAMILY_REQUIRED", "Bạn chưa thuộc gia đình nào", objectMapper);
            return;
        }
        ApiAuthenticationEntryPoint.write(response, HttpServletResponse.SC_FORBIDDEN,
                "FORBIDDEN", "Bạn không có quyền thực hiện thao tác này", objectMapper);
    }
}
