package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.UserResponse;
import com.familyfinance.dto.family.InvitationPreviewDTO;
import com.familyfinance.service.family.InvitationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 010 contracts §D: lời mời phía người được mời. Xem trước là public; chấp nhận cần đăng nhập. */
@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    /** Xem trước lời mời theo mã, không cần đăng nhập. */
    @GetMapping("/{code}")
    public ApiResponse<InvitationPreviewDTO> preview(@PathVariable String code, HttpServletRequest http) {
        return ApiResponse.success(invitationService.preview(code, http.getRemoteAddr()));
    }

    /** Chấp nhận lời mời và vào gia đình. */
    @PostMapping("/{code}/accept")
    public ApiResponse<UserResponse> accept(@PathVariable String code, HttpServletRequest http) {
        return ApiResponse.success(invitationService.accept(code, http.getRemoteAddr()));
    }
}
