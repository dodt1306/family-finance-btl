package com.familyfinance.service.auth;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.User;
import com.familyfinance.domain.enumtype.SessionRevokeReason;
import com.familyfinance.dto.ChangePasswordRequest;
import com.familyfinance.dto.LoginRequest;
import com.familyfinance.dto.LoginResponse;
import com.familyfinance.dto.RegisterRequest;
import com.familyfinance.dto.UserResponse;
import com.familyfinance.dto.auth.AvailabilityDTO;
import com.familyfinance.dto.auth.UpdateProfileRequest;
import com.familyfinance.mapper.AuthMapper;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.family.InvitationService;
import com.familyfinance.service.mail.MailService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** 010 contracts §B: đăng nhập, đăng ký, hồ sơ, đổi mật khẩu, đăng xuất (research R1, R4–R7). */
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final Pattern USERNAME = Pattern.compile("^[a-z0-9._]{3,30}$");
    public static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static final String BAD_CREDENTIALS = "Tên đăng nhập/email hoặc mật khẩu không đúng";

    private final UserRepo userRepo;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final AuthThrottleService throttle;
    private final AuthMapper mapper;
    private final FamilyContext familyContext;
    private final Clock clock;
    private final InvitationService invitationService;
    private final MailService mailService;

    /** Hash BCrypt giả để thời gian phản hồi không lộ việc tài khoản có tồn tại (research R5, FR-012). */
    private volatile String dummyHash;

    /* ============================ Đăng nhập ============================ */

    /** Đăng nhập: kiểm tra khóa tạm, so mật khẩu băm rồi cấp phiên mới. */
    @Transactional
    public LoginResponse login(LoginRequest req, String userAgent) {
        String input = normalizeIdentifier(req.getUsername());
        Optional<User> found = input.contains("@") ? userRepo.findByEmailLower(input) : userRepo.findByUsernameLower(input);
        // Tồn tại: khóa theo tài khoản (đổi qua lại tên / email không lách được). Không tồn tại: khóa theo chuỗi nhập,
        // để người ngoài thấy cùng hành vi khóa (research R6).
        String key = found.map(u -> "login:user:" + u.getId())
                .orElseGet(() -> AuthThrottleService.hashed("login:id:", input));

        throttle.check(key);
        boolean matches;
        if (found.isPresent()) {
            matches = passwordEncoder.matches(req.getPassword(), found.get().getPassword());
        } else {
            passwordEncoder.matches(req.getPassword(), dummyHash());
            matches = false;
        }
        if (!matches) {
            AuthThrottlePolicy.Decision d = throttle.recordFailure(key, throttle.loginRule());
            if (d.locked()) {
                throw AuthThrottleService.locked(key, d.retryAfterSeconds());
            }
            throw new BusinessException("AUTH_001", BAD_CREDENTIALS);
        }
        throttle.reset(key);
        User user = found.get();
        user.setLastLoginAt(clock.instant());
        userRepo.save(user);
        SessionService.Issued issued = sessionService.create(user, Boolean.TRUE.equals(req.getRememberMe()), userAgent);
        return mapper.toLogin(user, issued);
    }

    /* ============================ Đăng ký ============================ */

    /**
     * FR-001–FR-005, research R7: tạo tài khoản và đăng nhập ngay. Không nhận familyId (FR-010).
     * Gửi lại cùng requestId với đúng mật khẩu trả phiên của tài khoản đã tạo.
     */
    @Transactional
    public LoginResponse register(RegisterRequest req, String userAgent) {
        if (req.getFamilyId() != null) {
            throw new BusinessException("FAMILY_JOIN_REQUIRES_INVITATION", "Chỉ tham gia gia đình được bằng lời mời");
        }
        String username = req.getUsername().trim().toLowerCase(Locale.ROOT);
        String email = req.getEmail().trim();
        String displayName = req.getDisplayName().trim();
        boolean remember = Boolean.TRUE.equals(req.getRememberMe());

        if (req.getRequestId() != null) {
            Optional<User> existing = userRepo.findByRegistrationRequestId(req.getRequestId());
            if (existing.isPresent()) {
                User u = existing.get();
                if (!passwordEncoder.matches(req.getPassword(), u.getPassword())) {
                    throw usernameTaken();
                }
                return mapper.toLogin(u, sessionService.create(u, remember, userAgent));
            }
        }

        if (!USERNAME.matcher(username).matches()) {
            throw fieldError("username", "Tên đăng nhập 3–30 ký tự: chữ cái không dấu, số, dấu chấm, gạch dưới");
        }
        if (displayName.isEmpty()) {
            throw fieldError("displayName", "Vui lòng nhập tên hiển thị");
        }
        if (userRepo.existsByUsernameLower(username)) {
            throw usernameTaken();
        }
        if (userRepo.existsByEmailLower(email.toLowerCase(Locale.ROOT))) {
            throw new BusinessException("AUTH_EMAIL_TAKEN", "Email đã được sử dụng");
        }
        PasswordPolicy.require(req.getPassword(), username);
        beforeCreate(req);

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setDisplayName(displayName);
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setRegistrationRequestId(req.getRequestId());
        user.setPasswordChangedAt(clock.instant());
        user.setLastLoginAt(clock.instant());
        user = userRepo.saveAndFlush(user);

        user = afterCreate(user, req);
        return mapper.toLogin(user, sessionService.create(user, remember, userAgent));
    }

    /** US3: mã mời sai định dạng → lỗi trước khi tạo tài khoản. */
    private void beforeCreate(RegisterRequest req) {
        if (req.getInvitationCode() != null && !req.getInvitationCode().isBlank()) {
            invitationService.requireValidFormat(req.getInvitationCode());
        }
    }

    /** US3 (research R7): vào gia đình trong cùng giao dịch; lời mời lỗi thì rollback cả tài khoản. */
    private User afterCreate(User user, RegisterRequest req) {
        if (req.getInvitationCode() == null || req.getInvitationCode().isBlank()) {
            return user;
        }
        String code = invitationService.requireValidFormat(req.getInvitationCode());
        invitationService.joinWithInvitation(user.getId(), code, null);
        return userRepo.findById(user.getId()).orElseThrow();
    }

    /** FR-002: kiểm tra trùng khi rời ô. Giá trị sai định dạng → null. Giới hạn theo IP (research R6). */
    @Transactional(readOnly = true)
    public AvailabilityDTO availability(String username, String email, String ip) {
        String key = "avail:ip:" + ip;
        throttle.check(key);
        throttle.recordFailure(key, throttle.availabilityRule());
        AvailabilityDTO dto = new AvailabilityDTO();
        if (username != null) {
            String u = username.trim().toLowerCase(Locale.ROOT);
            dto.setUsernameAvailable(USERNAME.matcher(u).matches() ? !userRepo.existsByUsernameLower(u) : null);
        }
        if (email != null) {
            String e = email.trim().toLowerCase(Locale.ROOT);
            dto.setEmailAvailable(EMAIL.matcher(e).matches() && e.length() <= 254
                    ? !userRepo.existsByEmailLower(e) : null);
        }
        return dto;
    }

    /* ============================ Hồ sơ ============================ */

    /** Thông tin người dùng đang đăng nhập. */
    @Transactional(readOnly = true)
    public UserResponse me() {
        return mapper.toMe(currentUser());
    }

    /**
     * FR-038: sửa tên hiển thị / email. Đổi email cần mật khẩu hiện tại; email cũ nhận thư báo.
     */
    @Transactional
    public UserResponse updateProfile(UpdateProfileRequest req) {
        User user = currentUser();
        if (req.getDisplayName() != null) {
            String name = req.getDisplayName().trim();
            if (name.isEmpty() || name.length() > 60) {
                throw fieldError("displayName", "Tên hiển thị gồm 1–60 ký tự");
            }
            user.setDisplayName(name);
        }
        String oldEmail = user.getEmail();
        boolean emailChanged = false;
        if (req.getEmail() != null) {
            String email = req.getEmail().trim();
            String lowered = email.toLowerCase(Locale.ROOT);
            if (oldEmail == null || !oldEmail.trim().equalsIgnoreCase(email)) {
                if (req.getCurrentPassword() == null || req.getCurrentPassword().isBlank()) {
                    throw new BusinessException("AUTH_CURRENT_PASSWORD_REQUIRED", "Nhập mật khẩu hiện tại để đổi email");
                }
                if (!passwordEncoder.matches(req.getCurrentPassword(), user.getPassword())) {
                    throw new BusinessException("AUTH_007", "Mật khẩu hiện tại không đúng");
                }
                if (userRepo.findByEmailLower(lowered).filter(u -> !u.getId().equals(user.getId())).isPresent()) {
                    throw new BusinessException("AUTH_EMAIL_TAKEN", "Email đã được sử dụng");
                }
                user.setEmail(email);
                emailChanged = true;
            }
        }
        userRepo.saveAndFlush(user);
        if (emailChanged && oldEmail != null && !oldEmail.isBlank()) {
            mailService.sendEmailChanged(user, oldEmail);
        }
        return mapper.toMe(user);
    }

    /* ============================ Mật khẩu, phiên ============================ */

    /** FR-017: đổi mật khẩu thu hồi mọi phiên khác, giữ phiên hiện tại. */
    @Transactional
    public User changePassword(ChangePasswordRequest req) {
        User user = currentUser();
        if (!passwordEncoder.matches(req.getOldPassword(), user.getPassword())) {
            throw new BusinessException("AUTH_007", "Mật khẩu hiện tại không đúng");
        }
        PasswordPolicy.require(req.getNewPassword(), user.getUsername());
        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        user.setPasswordChangedAt(clock.instant());
        userRepo.save(user);
        sessionService.revokeAllExcept(user.getId(), familyContext.getCurrentSessionId(),
                SessionRevokeReason.PASSWORD_CHANGED);
        mailService.sendPasswordChanged(user);
        return user;
    }

    /** Thu hồi phiên hiện tại nếu có; không có phiên thì không làm gì (luôn 200). */
    @Transactional
    public void logout() {
        sessionService.revoke(familyContext.getCurrentSessionId(), SessionRevokeReason.LOGOUT);
    }

    /** Thu hồi mọi phiên khác của người dùng. */
    @Transactional
    public Map<String, Integer> logoutOthers() {
        int n = sessionService.revokeAllExcept(familyContext.getCurrentUserId(), familyContext.getCurrentSessionId(),
                SessionRevokeReason.LOGOUT_OTHERS);
        return Map.of("revoked", n);
    }

    /* ============================ Tiện ích ============================ */

    /** Người dùng đang đăng nhập đọc từ CSDL. */
    User currentUser() {
        return userRepo.findById(familyContext.getCurrentUserId())
                .orElseThrow(() -> new BusinessException("AUTH_REQUIRED", "Vui lòng đăng nhập"));
    }

    /** Mã băm giả để thời gian phản hồi như nhau khi tài khoản không tồn tại. */
    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        }
        return dummyHash;
    }

    /** Bỏ khoảng trắng và viết thường tên đăng nhập / email. */
    static String normalizeIdentifier(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Lỗi tên đăng nhập đã có người dùng. */
    private static BusinessException usernameTaken() {
        return new BusinessException("AUTH_003", "Tên đăng nhập đã được sử dụng");
    }

    /** Lỗi gắn với một ô của form (data.fieldErrors, FR-002). */
    static BusinessException fieldError(String field, String message) {
        return new BusinessException("VALIDATION_ERROR", field + ": " + message,
                Map.of("fieldErrors", Map.of(field, message)));
    }
}
