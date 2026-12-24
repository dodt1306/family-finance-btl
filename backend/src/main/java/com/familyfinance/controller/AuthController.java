package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.ChangePasswordRequest;
import com.familyfinance.dto.LoginRequest;
import com.familyfinance.dto.LoginResponse;
import com.familyfinance.dto.RegisterRequest;
import com.familyfinance.dto.UserResponse;
import com.familyfinance.dto.auth.AvailabilityDTO;
import com.familyfinance.dto.auth.ForgotPasswordRequest;
import com.familyfinance.dto.auth.ResetPasswordRequest;
import com.familyfinance.dto.auth.ResetTokenStatusDTO;
import com.familyfinance.dto.auth.UpdateProfileRequest;
import com.familyfinance.service.auth.AuthService;
import com.familyfinance.service.auth.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 010 contracts §B: controller mỏng, mọi logic trong AuthService (Nguyên tắc IV). Lỗi đi qua
 * GlobalExceptionHandler với HTTP status đúng nghĩa (không còn HTTP 200 + status:"error").
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    /** Đăng nhập bằng tên đăng nhập hoặc email; trả về token và thông tin người dùng. */
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return ApiResponse.success(authService.login(request, http.getHeader("User-Agent")));
    }

    /** 010: đăng ký xong là đăng nhập luôn (FR-004); trả cùng dạng với login. */
    @PostMapping("/register")
    public ApiResponse<LoginResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return ApiResponse.success(authService.register(request, http.getHeader("User-Agent")));
    }

    /** Kiểm tra tên đăng nhập / email còn dùng được không khi đăng ký. */
    @GetMapping("/availability")
    public ApiResponse<AvailabilityDTO> availability(@RequestParam(required = false) String username,
                                                     @RequestParam(required = false) String email,
                                                     HttpServletRequest http) {
        return ApiResponse.success(authService.availability(username, email, http.getRemoteAddr()));
    }

    /** Thông tin người dùng đang đăng nhập. */
    @GetMapping("/me")
    public ApiResponse<UserResponse> getCurrentUser() {
        return ApiResponse.success(authService.me());
    }

    /** Cập nhật hồ sơ cá nhân. */
    @PatchMapping("/me")
    public ApiResponse<UserResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return ApiResponse.success(authService.updateProfile(request));
    }

    /** Đổi mật khẩu (phải nhập đúng mật khẩu cũ). */
    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(request);
        return ApiResponse.success();
    }

    /** Public: luôn 200, kể cả khi không có token hoặc phiên đã bị thu hồi (contracts §B). */
    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        authService.logout();
        return ApiResponse.success();
    }

    /** Đăng xuất mọi thiết bị khác, trả về số phiên đã thu hồi. */
    @PostMapping("/logout-others")
    public ApiResponse<Map<String, Integer>> logoutOthers() {
        return ApiResponse.success(authService.logoutOthers());
    }

    /** FR-035: luôn cùng một phản hồi, dù email có thuộc tài khoản nào hay không. */
    @PostMapping("/password/forgot")
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req, HttpServletRequest http) {
        passwordResetService.forgot(req.getEmail(), req.getAppOrigin(), http.getRemoteAddr());
        return ApiResponse.success();
    }

    /** Trạng thái của liên kết đặt lại mật khẩu. */
    @GetMapping("/password/reset/{token}")
    public ApiResponse<ResetTokenStatusDTO> resetTokenStatus(@PathVariable String token) {
        return ApiResponse.success(passwordResetService.status(token));
    }

    /** Đặt mật khẩu mới bằng liên kết đã gửi qua email. */
    @PostMapping("/password/reset")
    public ApiResponse<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        return ApiResponse.success(passwordResetService.reset(req.getToken(), req.getNewPassword()));
    }
}
