package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.family.ActivityPageDTO;
import com.familyfinance.dto.family.ChangeRoleRequest;
import com.familyfinance.dto.family.CreateFamilyRequest;
import com.familyfinance.dto.family.CreateInvitationRequest;
import com.familyfinance.dto.family.FamilyDTO;
import com.familyfinance.dto.family.FamilyMemberDTO;
import com.familyfinance.dto.family.InvitationDTO;
import com.familyfinance.dto.family.LeaveResultDTO;
import com.familyfinance.dto.family.RenameFamilyRequest;
import com.familyfinance.service.family.FamilyActivityService;
import com.familyfinance.service.family.FamilyService;
import com.familyfinance.service.family.InvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 010 contracts §C: gia đình, thành viên, lời mời, nhật ký. Controller mỏng (Nguyên tắc IV). */
@RestController
@RequestMapping("/api/families")
@RequiredArgsConstructor
public class FamilyController {

    private final FamilyService familyService;
    private final InvitationService invitationService;
    private final FamilyActivityService activityService;

    /** Tạo gia đình mới; người tạo trở thành quản trị viên. */
    @PostMapping
    public ResponseEntity<ApiResponse<FamilyDTO>> create(@Valid @RequestBody CreateFamilyRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(familyService.create(req)));
    }

    /** Thông tin gia đình hiện tại. */
    @GetMapping("/current")
    public ApiResponse<FamilyDTO> current() {
        return ApiResponse.success(familyService.current());
    }

    /** Danh sách thành viên. */
    @GetMapping("/current/members")
    public ApiResponse<List<FamilyMemberDTO>> members() {
        return ApiResponse.success(familyService.members());
    }

    /** Các lời mời còn hiệu lực (chỉ quản trị viên). */
    @GetMapping("/current/invitations")
    public ApiResponse<List<InvitationDTO>> invitations() {
        return ApiResponse.success(invitationService.listActive());
    }

    /** Tạo lời mời tham gia gia đình. */
    @PostMapping("/current/invitations")
    public ResponseEntity<ApiResponse<InvitationDTO>> createInvitation(@Valid @RequestBody CreateInvitationRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(invitationService.create(req)));
    }

    /** Thu hồi lời mời. */
    @DeleteMapping("/current/invitations/{id}")
    public ApiResponse<InvitationDTO> revokeInvitation(@PathVariable UUID id) {
        return ApiResponse.success(invitationService.revoke(id));
    }

    /** Đổi tên gia đình. */
    @PatchMapping("/current")
    public ApiResponse<FamilyDTO> rename(@Valid @RequestBody RenameFamilyRequest req) {
        return ApiResponse.success(familyService.rename(req.getName()));
    }

    /** Đổi vai trò của thành viên (ADMIN / MEMBER). */
    @PatchMapping("/current/members/{userId}/role")
    public ApiResponse<FamilyMemberDTO> changeRole(@PathVariable UUID userId, @Valid @RequestBody ChangeRoleRequest req) {
        return ApiResponse.success(familyService.changeRole(userId, req.getRole()));
    }

    /** Xóa thành viên khỏi gia đình. */
    @DeleteMapping("/current/members/{userId}")
    public ApiResponse<Map<String, Boolean>> removeMember(@PathVariable UUID userId) {
        return ApiResponse.success(familyService.removeMember(userId));
    }

    /** Chỉ cần đăng nhập (SecurityConfig): người vừa bị xóa bấm lại nhận FAMILY_REQUIRED rõ ràng. */
    @PostMapping("/current/leave")
    public ApiResponse<LeaveResultDTO> leave() {
        return ApiResponse.success(familyService.leave());
    }

    /** Nhật ký hoạt động của gia đình, tải theo trang. */
    @GetMapping("/current/activities")
    public ApiResponse<ActivityPageDTO> activities(@RequestParam(required = false) Long before,
                                                   @RequestParam(required = false) Integer size) {
        return ApiResponse.success(activityService.page(before, size));
    }
}
