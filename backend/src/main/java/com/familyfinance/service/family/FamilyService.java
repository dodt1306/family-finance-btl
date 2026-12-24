package com.familyfinance.service.family;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Family;
import com.familyfinance.domain.entity.User;
import com.familyfinance.domain.enumtype.FamilyActivityType;
import com.familyfinance.dto.family.CreateFamilyRequest;
import com.familyfinance.dto.family.FamilyDTO;
import com.familyfinance.dto.family.FamilyMemberDTO;
import com.familyfinance.dto.family.LeaveResultDTO;
import com.familyfinance.mapper.FamilyMapper;
import com.familyfinance.repository.FamilyInvitationRepo;
import com.familyfinance.repository.FamilyRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 010 contracts §C: gia đình và thành viên (research R7, R9). */
@Service
@RequiredArgsConstructor
public class FamilyService {

    public static final String ADMIN = "ADMIN";
    public static final String MEMBER = "MEMBER";

    private final FamilyRepo familyRepo;
    private final FamilyInvitationRepo invitationRepo;
    private final UserRepo userRepo;
    private final FamilyActivityService activities;
    private final FamilyMapper mapper;
    private final FamilyContext familyContext;
    private final Clock clock;

    /** FR-007: tạo gia đình, người tạo là Quản trị. Gửi lại cùng requestId trả gia đình đã tạo (FR-005). */
    @Transactional
    public FamilyDTO create(CreateFamilyRequest req) {
        User user = currentUser();
        if (req.getRequestId() != null) {
            Optional<Family> existing = familyRepo.findByCreateRequestId(req.getRequestId());
            if (existing.isPresent() && user.getId().equals(existing.get().getCreatedBy())
                    && user.getFamily() != null && user.getFamily().getId().equals(existing.get().getId())) {
                return toDto(existing.get(), user.getRole());
            }
        }
        if (user.getFamily() != null) {
            throw alreadyMember(user.getFamily().getName());
        }
        String name = req.getName().trim();
        Family family = new Family();
        family.setName(name);
        family.setCreatedBy(user.getId());
        family.setCreateRequestId(req.getRequestId());
        family = familyRepo.saveAndFlush(family);

        if (userRepo.joinFamily(user.getId(), family.getId(), ADMIN, clock.instant()) != 1) {
            throw alreadyMember(null);
        }
        activities.record(family.getId(), FamilyActivityType.FAMILY_CREATED, user.getId(), null, null,
                Map.of("name", name));
        return mapper.toDto(familyRepo.findById(family.getId()).orElseThrow(),
                new FamilyMapper.FamilyStats(1, ADMIN, null));
    }

    /** contracts §C.2: pendingInvitationCount chỉ có khi người gọi là Quản trị. */
    @Transactional(readOnly = true)
    public FamilyDTO current() {
        User user = currentMember();
        Family family = user.getFamily();
        long members = userRepo.countByFamily_Id(family.getId());
        Integer pending = ADMIN.equals(user.getRole())
                ? (int) invitationRepo.countActive(family.getId(), clock.instant()) : null;
        return mapper.toDto(family, new FamilyMapper.FamilyStats(members, user.getRole(), pending));
    }

    /** contracts §C.3: Quản trị trước, rồi theo ngày tham gia. */
    @Transactional(readOnly = true)
    public List<FamilyMemberDTO> members() {
        User user = currentMember();
        return userRepo.findByFamily_IdOrderByRoleAscFamilyJoinedAtAsc(user.getFamily().getId()).stream()
                .map(u -> mapper.toMemberDto(u, user.getId()))
                .toList();
    }

    /* ============================ Quản lý (research R9) ============================ */
    // Mọi thao tác: khóa hàng gia đình trước, rồi đọc lại vai trò người gọi từ DB. Hai thao tác đồng thời được
    // tuần tự hóa, nên bất biến "luôn còn ít nhất một Quản trị" đúng cả khi đồng thời (FR-031).

    /** Đổi tên gia đình (chỉ quản trị viên) và ghi nhật ký. */
    @Transactional
    public FamilyDTO rename(String rawName) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Family family = familyRepo.lockById(familyId).orElseThrow(FamilyService::familyRequired);
        User admin = lockedAdmin(familyId);
        String name = rawName.trim();
        String from = family.getName();
        if (!name.equals(from)) {
            family.setName(name);
            familyRepo.saveAndFlush(family);
            Map<String, Object> details = new HashMap<>();
            details.put("from", from);
            details.put("to", name);
            activities.record(familyId, FamilyActivityType.FAMILY_RENAMED, admin.getId(), null, null, details);
        }
        return toDto(family, ADMIN, familyId);
    }

    /** Đổi vai trò thành viên; gia đình luôn còn ít nhất một quản trị viên. */
    @Transactional
    public FamilyMemberDTO changeRole(UUID targetId, String role) {
        UUID familyId = familyContext.getCurrentFamilyId();
        familyRepo.lockById(familyId).orElseThrow(FamilyService::familyRequired);
        User admin = lockedAdmin(familyId);
        User target = memberOf(familyId, targetId);
        String from = target.getRole();
        if (!role.equals(from)) {
            if (ADMIN.equals(from) && userRepo.countByFamily_IdAndRole(familyId, ADMIN) <= 1) {
                throw lastAdmin();
            }
            userRepo.changeRole(targetId, familyId, role);
            Map<String, Object> details = new HashMap<>();
            details.put("from", from);
            details.put("to", role);
            activities.record(familyId, FamilyActivityType.ROLE_CHANGED, admin.getId(), targetId, null, details);
        }
        return mapper.toMemberDto(userRepo.findById(targetId).orElseThrow(), admin.getId());
    }

    /** Xóa thành viên khỏi gia đình; không tự xóa chính mình. */
    @Transactional
    public Map<String, Boolean> removeMember(UUID targetId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        familyRepo.lockById(familyId).orElseThrow(FamilyService::familyRequired);
        User admin = lockedAdmin(familyId);
        if (admin.getId().equals(targetId)) {
            throw new BusinessException("FAMILY_CANNOT_REMOVE_SELF", "Dùng \"Rời gia đình\" để tự rời");
        }
        User target = memberOf(familyId, targetId);
        String role = target.getRole();
        userRepo.leaveFamily(targetId, familyId);
        activities.record(familyId, FamilyActivityType.MEMBER_REMOVED, admin.getId(), targetId, null,
                Map.of("role", role));
        return Map.of("removed", true);
    }

    /**
     * FR-030–FR-032: tự rời gia đình. Quản trị duy nhất khi còn người khác → FAMILY_LAST_ADMIN. Người cuối cùng:
     * gia đình trống thì bị giải tán, có dữ liệu tài chính thì FAMILY_LAST_MEMBER_HAS_DATA.
     */
    @Transactional
    public LeaveResultDTO leave() {
        User me = currentUser();
        if (me.getFamily() == null) {
            throw familyRequired();
        }
        UUID familyId = me.getFamily().getId();
        familyRepo.lockById(familyId).orElseThrow(FamilyService::familyRequired);
        me = userRepo.findById(me.getId()).orElseThrow();
        if (me.getFamily() == null || !familyId.equals(me.getFamily().getId())) {
            throw familyRequired();
        }
        String role = me.getRole();
        long members = userRepo.countByFamily_Id(familyId);
        if (members > 1) {
            if (ADMIN.equals(role) && userRepo.countByFamily_IdAndRole(familyId, ADMIN) <= 1) {
                throw lastAdmin();
            }
            userRepo.leaveFamily(me.getId(), familyId);
            activities.record(familyId, FamilyActivityType.MEMBER_LEFT, me.getId(), me.getId(), null,
                    Map.of("role", role));
            return new LeaveResultDTO(false);
        }
        if (familyRepo.hasFinancialData(familyId)) {
            throw new BusinessException("FAMILY_LAST_MEMBER_HAS_DATA",
                    "Bạn là thành viên cuối và gia đình đã có dữ liệu tài chính, nên không thể rời");
        }
        userRepo.leaveFamily(me.getId(), familyId);
        familyRepo.flush();
        familyRepo.dissolve(familyId);
        return new LeaveResultDTO(true);
    }

    /* ============================ Tiện ích ============================ */

    /** Người gọi (đọc lại sau khi khóa gia đình) phải là Quản trị của gia đình này. */
    private User lockedAdmin(UUID familyId) {
        User u = currentUser();
        if (u.getFamily() == null || !familyId.equals(u.getFamily().getId())) {
            throw familyRequired();
        }
        if (!ADMIN.equals(u.getRole())) {
            throw adminRequired();
        }
        return u;
    }

    /** Người dùng phải đang là thành viên của gia đình. */
    private User memberOf(UUID familyId, UUID userId) {
        return userRepo.findById(userId)
                .filter(u -> u.getFamily() != null && familyId.equals(u.getFamily().getId()))
                .orElseThrow(() -> new BusinessException("FAMILY_MEMBER_NOT_FOUND", "Thành viên không còn trong gia đình"));
    }

    /** Gia đình kèm số thành viên; quản trị viên thấy thêm số lời mời đang chờ. */
    private FamilyDTO toDto(Family family, String myRole, UUID familyId) {
        long members = userRepo.countByFamily_Id(familyId);
        Integer pending = ADMIN.equals(myRole) ? (int) invitationRepo.countActive(familyId, clock.instant()) : null;
        return mapper.toDto(family, new FamilyMapper.FamilyStats(members, myRole, pending));
    }

    /** Lỗi khi thao tác làm gia đình không còn quản trị viên. */
    private static BusinessException lastAdmin() {
        return new BusinessException("FAMILY_LAST_ADMIN", "Gia đình cần ít nhất một Quản trị: hãy chỉ định người khác trước");
    }

    /** Lỗi chưa thuộc gia đình nào. */
    private static BusinessException familyRequired() {
        return new BusinessException("FAMILY_REQUIRED", "Bạn chưa thuộc gia đình nào");
    }

    /** Người dùng hiện tại, đọc lại từ DB; phải đang thuộc gia đình. */
    User currentMember() {
        User user = currentUser();
        if (user.getFamily() == null) {
            throw familyRequired();
        }
        return user;
    }

    /** Lỗi thao tác chỉ dành cho quản trị viên. */
    static BusinessException adminRequired() {
        return new BusinessException("FAMILY_ADMIN_REQUIRED", "Chỉ Quản trị gia đình làm được thao tác này");
    }

    /** Người dùng đang đăng nhập đọc từ CSDL. */
    User currentUser() {
        return userRepo.findById(familyContext.getCurrentUserId())
                .orElseThrow(() -> new BusinessException("AUTH_REQUIRED", "Vui lòng đăng nhập"));
    }

    /** Gia đình kèm số thành viên, không có số lời mời. */
    FamilyDTO toDto(Family family, String myRole) {
        long members = userRepo.countByFamily_Id(family.getId());
        return mapper.toDto(family, new FamilyMapper.FamilyStats(members, myRole, null));
    }

    /** Lỗi đang thuộc một gia đình khác. */
    static BusinessException alreadyMember(String familyName) {
        return new BusinessException("FAMILY_ALREADY_MEMBER", "Bạn đang thuộc một gia đình khác",
                familyName == null ? null : Map.of("familyName", familyName));
    }

}
