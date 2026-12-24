package com.familyfinance.security;

import com.familyfinance.service.auth.SessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 010 research R1, R13: xác thực Bearer token qua phiên trong DB. Token không hợp lệ không chặn request ở đây;
 * lý do được ghi vào thuộc tính {@link #AUTH_ERROR_ATTRIBUTE} để entry point trả 401 đúng mã nếu endpoint cần
 * đăng nhập. Endpoint public (đăng nhập, đăng xuất…) vẫn chạy bình thường.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_ATTRIBUTE = "ff.auth.error";

    private final SessionService sessionService;

    /** Đọc token, kiểm tra phiên rồi đặt người dùng vào SecurityContext; lỗi được ghi lại để trả 401 đúng mã. */
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String jwt = extractJwtFromRequest(request);
        if (StringUtils.hasText(jwt)) {
            try {
                SessionService.AuthResult result = sessionService.authenticate(jwt);
                if (result.ok()) {
                    CustomUserDetails details = new CustomUserDetails(result.user(), result.sessionId());
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                } else {
                    request.setAttribute(AUTH_ERROR_ATTRIBUTE, result.errorCode());
                }
            } catch (RuntimeException e) {
                logger.error("Không xác thực được phiên đăng nhập", e);
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, SessionService.SESSION_EXPIRED);
            }
        }
        filterChain.doFilter(request, response);
    }

    /** Lấy token từ header Authorization: Bearer ... */
    private String extractJwtFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
