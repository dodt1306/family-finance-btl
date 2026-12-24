package com.familyfinance.service.family;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.Family;
import com.familyfinance.domain.entity.FamilyInvitation;
import com.familyfinance.domain.entity.User;
import com.familyfinance.domain.enumtype.FamilyActivityType;
import com.familyfinance.domain.enumtype.InvitationStatus;
import com.familyfinance.dto.UserResponse;
import com.familyfinance.dto.family.CreateInvitationRequest;
import com.familyfinance.dto.family.InvitationDTO;
import com.familyfinance.dto.family.InvitationPreviewDTO;
import com.familyfinance.dto.gmail.UserRefDTO;
import com.familyfinance.mapper.AuthMapper;
import com.familyfinance.mapper.FamilyMapper;
import com.familyfinance.repository.FamilyInvitationRepo;
import com.familyfinance.repository.FamilyRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.auth.AuthThrottleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 010 contracts §C.5, §D; research R8, R9: lời mời. Thêm thành viên chỉ qua lời mời (FR-010, FR-026).
 * Mọi thao tác đổi tư cách thành viên khóa hàng gia đình trước.
 */
@Service
@RequiredArgsConstructor
public class InvitationService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final FamilyInvitationRepo invitationRepo;
    private final FamilyRepo familyRepo;
    private final UserRepo userRepo;
    private final FamilyActivityService activities;
    private final FamilyMapper mapper;
    private final AuthMapper authMapper;
    private final AuthThrottleService throttle;
    private final AuthProperties props;
    private final FamilyContext familyContext;
    private final Clock clock;

    /* ============================ Phía Quản trị ============================ */

    /** Tạo lời mời (chỉ quản trị viên); gửi lại cùng yêu cầu trả về lời mời cũ. */
    @Transactional
    public InvitationDTO create(CreateInvitationRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        familyRepo.lockById(familyId).orElseThrow(InvitationService::familyRequired);
        User admin = requireAdmin(familyId);
        if (req.getRequestId() != null) {
            Optional<FamilyInvitation> existing = invitationRepo.findByFamilyIdAndRequestId(familyId, req.getRequestId());
            if (existing.isPresent()) {
                return toDto(existing.get(), familyId);
            }
        }
        Instant now = clock.instant();
        if (invitationRepo.countActive(familyId, now) >= props.getInvitation().getMaxPending()) {
            throw new BusinessException("INVITATION_LIMIT_REACHED",
                    "Đã có " + props.getInvitation().getMaxPending() + " lời mời đang chờ: hãy thu hồi bớt");
        }
        FamilyInvitation inv = new FamilyInvitation();
        inv.setId(UUID.randomUUID());
        inv.setFamilyId(familyId);
        inv.setCode(uniqueCode());
        inv.setRole(req.getRole() == null || req.getRole().isBlank() ? FamilyService.MEMBER : req.getRole());
        inv.setNote(blankToNull(req.getNote()));
        inv.setCreatedBy(admin.getId());
        inv.setCreatedAt(now);
        inv.setExpiresAt(now.plus(Duration.ofDays(props.getInvitation().getTtlDays())));
        inv.setStatus(InvitationStatus.PENDING);
        inv.setRequestId(req.getRequestId());
        invitationRepo.saveAndFlush(inv);

        Map<String, Object> details = new HashMap<>();
        details.put("role", inv.getRole());
        details.put("note", inv.getNote());
        activities.record(familyId, FamilyActivityType.INVITATION_CREATED, admin.getId(), null, inv.getId(), details);
        return toDto(inv, familyId);
    }

    /** Các lời mời còn hiệu lực. */
    @Transactional(readOnly = true)
    public List<InvitationDTO> listActive() {
        UUID familyId = familyContext.getCurrentFamilyId();
        requireAdmin(familyId);
        return invitationRepo.findActive(familyId, clock.instant()).stream()
                .map(i -> toDto(i, familyId))
                .toList();
    }

    /** Thu hồi lời mời đang chờ. */
    @Transactional
    public InvitationDTO revoke(UUID id) {
        UUID familyId = familyContext.getCurrentFamilyId();
        familyRepo.lockById(familyId).orElseThrow(InvitationService::familyRequired);
        User admin = requireAdmin(familyId);
        FamilyInvitation inv = invitationRepo.findById(id)
                .filter(i -> i.getFamilyId().equals(familyId))
                .orElseThrow(InvitationService::notFound);
        Instant now = clock.instant();
        if (invitationRepo.markRevoked(id, admin.getId(), now) != 1) {
            throw invalid(inv.effectiveStatus(now));
        }
        Map<String, Object> details = new HashMap<>();
        details.put("note", inv.getNote());
        activities.record(familyId, FamilyActivityType.INVITATION_REVOKED, admin.getId(), null, id, details);
        return toDto(invitationRepo.findById(id).orElseThrow(), familyId);
    }

    /* ============================ Phía người được mời ============================ */

    /** Public; đọc phiên nếu có để trả viewer. Đếm lần dò sai (FR-024). */
    @Transactional(readOnly = true)
    public InvitationPreviewDTO preview(String rawCode, String ip) {
        String key = throttleKey(ip);
        throttle.check(key);
        String code = requireValidFormat(rawCode);
        FamilyInvitation inv = invitationRepo.findByCode(code).orElse(null);
        if (inv == null) {
            throttle.recordFailure(key, throttle.inviteRule());
            throw notFound();
        }
        Instant now = clock.instant();
        InvitationStatus status = inv.effectiveStatus(now);
        InvitationPreviewDTO dto = new InvitationPreviewDTO();
        dto.setStatus(status.name());
        if (status != InvitationStatus.PENDING) {
            throttle.recordFailure(key, throttle.inviteRule());
            return dto;
        }
        Family family = familyRepo.findById(inv.getFamilyId()).orElseThrow(InvitationService::notFound);
        dto.setFamilyName(family.getName());
        dto.setRole(inv.getRole());
        dto.setExpiresAt(inv.getExpiresAt());
        if (inv.getCreatedBy() != null) {
            userRepo.findById(inv.getCreatedBy()).ifPresent(u -> dto.setInviterName(u.effectiveName()));
        }
        familyContext.findCurrentUserId().flatMap(userRepo::findById).ifPresent(viewer -> {
            if (viewer.getFamily() == null) {
                dto.setViewer(new InvitationPreviewDTO.Viewer("NO_FAMILY", null));
            } else if (viewer.getFamily().getId().equals(inv.getFamilyId())) {
                dto.setViewer(new InvitationPreviewDTO.Viewer("SAME_FAMILY", null));
            } else {
                dto.setViewer(new InvitationPreviewDTO.Viewer("OTHER_FAMILY", viewer.getFamily().getName()));
            }
        });
        return dto;
    }

    /** Người đã đăng nhập, chưa có gia đình chấp nhận lời mời. Thuộc gia đình khác thì lời mời không bị dùng mất. */
    @Transactional
    public UserResponse accept(String rawCode, String ip) {
        String key = throttleKey(ip);
        throttle.check(key);
        String code = requireValidFormat(rawCode);
        User user = userRepo.findById(familyContext.getCurrentUserId())
                .orElseThrow(() -> new BusinessException("AUTH_REQUIRED", "Vui lòng đăng nhập"));
        if (user.getFamily() != null) {
            Optional<FamilyInvitation> inv = invitationRepo.findByCode(code);
            if (inv.isPresent() && inv.get().getFamilyId().equals(user.getFamily().getId())) {
                throw new BusinessException("FAMILY_ALREADY_IN_THIS_FAMILY", "Bạn đã là thành viên của gia đình này");
            }
            throw FamilyService.alreadyMember(user.getFamily().getName());
        }
        joinWithInvitation(user.getId(), code, key);
        return authMapper.toMe(userRepo.findById(user.getId()).orElseThrow());
    }

    /**
     * Vào gia đình bằng lời mời trong giao dịch hiện tại (dùng chung với đăng ký, research R7).
     * throttleKey null = không đếm lần dò (đăng ký kèm mã).
     */
    @Transactional
    public void joinWithInvitation(UUID userId, String code, String throttleKey) {
        FamilyInvitation inv = invitationRepo.findByCode(code).orElse(null);
        if (inv == null) {
            recordFailure(throttleKey);
            throw notFound();
        }
        familyRepo.lockById(inv.getFamilyId()).orElseThrow(InvitationService::notFound);
        Instant now = clock.instant();
        if (invitationRepo.markUsed(inv.getId(), userId, now) != 1) {
            recordFailure(throttleKey);
            FamilyInvitation fresh = invitationRepo.findById(inv.getId()).orElse(inv);
            throw invalid(fresh.effectiveStatus(now));
        }
        if (userRepo.joinFamily(userId, inv.getFamilyId(), inv.getRole(), now) != 1) {
            throw FamilyService.alreadyMember(null);
        }
        Map<String, Object> details = new HashMap<>();
        details.put("role", inv.getRole());
        details.put("via", "INVITATION");
        activities.record(inv.getFamilyId(), FamilyActivityType.MEMBER_JOINED, userId, userId, inv.getId(), details);
    }

    /** Chuẩn hóa mã; sai định dạng → INVITATION_INVALID_FORMAT. */
    public String requireValidFormat(String raw) {
        String code = InvitationCodes.normalize(raw);
        if (!InvitationCodes.isValid(code)) {
            throw new BusinessException("INVITATION_INVALID_FORMAT", "Mã mời gồm 8 ký tự");
        }
        return code;
    }

    /* ============================ Tiện ích ============================ */

    /** Khóa đếm số lần nhập mã sai, theo người dùng hoặc IP. */
    private String throttleKey(String ip) {
        return familyContext.findCurrentUserId()
                .map(id -> "invite:user:" + id)
                .orElseGet(() -> "invite:ip:" + ip);
    }

    /** Ghi một lần nhập mã sai. */
    private void recordFailure(String key) {
        if (key != null) {
            throttle.recordFailure(key, throttle.inviteRule());
        }
    }

    /** Người dùng phải là quản trị viên của gia đình. */
    private User requireAdmin(UUID familyId) {
        User u = userRepo.findById(familyContext.getCurrentUserId())
                .orElseThrow(() -> new BusinessException("AUTH_REQUIRED", "Vui lòng đăng nhập"));
        if (u.getFamily() == null || !u.getFamily().getId().equals(familyId)) {
            throw familyRequired();
        }
        if (!FamilyService.ADMIN.equals(u.getRole())) {
            throw FamilyService.adminRequired();
        }
        return u;
    }

    /** Sinh mã chưa ai dùng, thử tối đa 5 lần. */
    private String uniqueCode() {
        for (int i = 0; i < 5; i++) {
            String code = InvitationCodes.generate(RANDOM);
            if (!invitationRepo.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Không sinh được mã mời duy nhất");
    }

    /** Lời mời kèm tên người tạo. */
    private InvitationDTO toDto(FamilyInvitation inv, UUID familyId) {
        UserRefDTO createdBy = null;
        if (inv.getCreatedBy() != null) {
            UserRepo.UserDisplayRef ref = userRepo.displayRefsInFamily(familyId, List.of(inv.getCreatedBy()))
                    .get(inv.getCreatedBy());
            if (ref != null) {
                createdBy = new UserRefDTO(ref.getId(), ref.getUsername(), ref.getDisplayName(),
                        Boolean.TRUE.equals(ref.getCurrentMember()) ? null : Boolean.TRUE);
            }
        }
        return mapper.toInvitationDto(inv,
                new FamilyMapper.InvitationView(inv.effectiveStatus(clock.instant()).name(), createdBy));
    }

    /** Lỗi tương ứng với lời mời không dùng được. */
    private static BusinessException invalid(InvitationStatus status) {
        return switch (status) {
            case USED -> new BusinessException("INVITATION_USED", "Lời mời đã được dùng");
            case REVOKED -> new BusinessException("INVITATION_REVOKED", "Lời mời đã bị thu hồi");
            default -> new BusinessException("INVITATION_EXPIRED", "Lời mời đã hết hạn");
        };
    }

    /** Lỗi không tìm thấy lời mời. */
    private static BusinessException notFound() {
        return new BusinessException("INVITATION_NOT_FOUND", "Không tìm thấy lời mời");
    }

    /** Lỗi chưa thuộc gia đình nào. */
    private static BusinessException familyRequired() {
        return new BusinessException("FAMILY_REQUIRED", "Bạn chưa thuộc gia đình nào");
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
