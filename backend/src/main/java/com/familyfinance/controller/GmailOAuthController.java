package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.gmail.OAuthStartRequest;
import com.familyfinance.dto.gmail.OAuthStartResponse;
import com.familyfinance.service.gmail.GmailOAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

/**
 * 009 contracts/api.md §C: liên kết Gmail qua Google.
 * <ul>
 *   <li>{@code POST /api/gmail/oauth/start} (cần JWT): tạo phiên liên kết, trả URL màn hình đồng ý của Google.</li>
 *   <li>{@code GET /auth/callback} (permitAll, giữ đường dẫn đã đăng ký với Google): chuyển hướng về trang Cài đặt.</li>
 * </ul>
 */
@RestController
@RequiredArgsConstructor
public class GmailOAuthController {

    private final GmailOAuthService oauthService;

    /** Bắt đầu liên kết Gmail: trả về địa chỉ trang đồng ý của Google. */
    @PostMapping("/api/gmail/oauth/start")
    public ApiResponse<OAuthStartResponse> start(@Valid @RequestBody OAuthStartRequest req) {
        return ApiResponse.success(oauthService.start(req));
    }

    /** Google gọi về sau khi người dùng đồng ý / từ chối; chuyển hướng về trang Cài đặt kèm kết quả. */
    @GetMapping("/auth/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String state,
                                         @RequestParam(required = false) String code,
                                         @RequestParam(required = false) String error) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(oauthService.handleCallback(state, code, error)))
                .build();
    }
}
