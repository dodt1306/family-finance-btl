package com.familyfinance.security;

import com.familyfinance.common.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Người dùng / gia đình / phiên của request hiện tại. 010: tài khoản có thể chưa có gia đình. */
@Component
public class FamilyContext {

    /** Thông tin đăng nhập của yêu cầu hiện tại, rỗng nếu chưa đăng nhập. */
    private static Optional<CustomUserDetails> details() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails userDetails) {
            return Optional.of(userDetails);
        }
        return Optional.empty();
    }

    /** Như details() nhưng bắt buộc phải đăng nhập. */
    private static CustomUserDetails required() {
        return details().orElseThrow(() -> new IllegalStateException("No authenticated user found"));
    }

    /** Ném FAMILY_REQUIRED khi người dùng chưa thuộc gia đình nào (research R3, phòng thủ thêm một lớp). */
    public UUID getCurrentFamilyId() {
        UUID familyId = required().getFamilyId();
        if (familyId == null) {
            throw new BusinessException("FAMILY_REQUIRED", "Bạn chưa thuộc gia đình nào");
        }
        return familyId;
    }

    /** Gia đình hiện tại, rỗng nếu chưa có. */
    public Optional<UUID> findCurrentFamilyId() {
        return details().map(CustomUserDetails::getFamilyId);
    }

    /** Mã người dùng đang đăng nhập. */
    public UUID getCurrentUserId() {
        return required().getId();
    }

    /** Mã người dùng, rỗng nếu chưa đăng nhập. */
    public Optional<UUID> findCurrentUserId() {
        return details().map(CustomUserDetails::getId);
    }

    /** Tên đăng nhập hiện tại. */
    public String getCurrentUsername() {
        return required().getUsername();
    }

    /** Phiên của request hiện tại; null khi không đăng nhập bằng token. */
    public UUID getCurrentSessionId() {
        return details().map(CustomUserDetails::getSessionId).orElse(null);
    }

    /** Vai trò trong gia đình, null nếu chưa có. */
    public String getCurrentRole() {
        return details().map(CustomUserDetails::getRole).orElse(null);
    }

    /** Người dùng có phải quản trị viên không. */
    public boolean isCurrentAdmin() {
        return "ADMIN".equals(getCurrentRole());
    }

    /** Gia đình đã cho có phải gia đình hiện tại không. */
    public boolean isFamilyAccessible(UUID familyId) {
        return getCurrentFamilyId().equals(familyId);
    }

    /** Chặn truy cập dữ liệu của gia đình khác. */
    public void validateFamilyAccess(UUID familyId) {
        if (!isFamilyAccessible(familyId)) {
            throw new SecurityException("Access denied: You can only access your own family data");
        }
    }
}
