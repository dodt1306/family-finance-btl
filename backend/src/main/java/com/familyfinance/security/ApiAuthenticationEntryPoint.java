package com.familyfinance.security;

import com.familyfinance.dto.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 010 research R13: request cần đăng nhập mà không có phiên hợp lệ → 401 JSON với mã AUTH_*. */
@Component
@RequiredArgsConstructor
public class ApiAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    /** Trả 401 kèm mã cho biết chưa đăng nhập, phiên hết hạn hay phiên bị thu hồi. */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object attr = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        String code = attr instanceof String s ? s : "AUTH_REQUIRED";
        String message = switch (code) {
            case "AUTH_SESSION_EXPIRED" -> "Phiên đăng nhập đã hết hạn";
            case "AUTH_SESSION_REVOKED" -> "Phiên đăng nhập đã kết thúc trên thiết bị này";
            default -> "Vui lòng đăng nhập";
        };
        write(response, HttpServletResponse.SC_UNAUTHORIZED, code, message, objectMapper);
    }

    /** Ghi phản hồi lỗi JSON ra response. */
    static void write(HttpServletResponse response, int status, String code, String message,
                      ObjectMapper mapper) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), ApiResponse.error(code, message));
    }
}
