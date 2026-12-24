package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Family;
import com.familyfinance.domain.entity.FamilyActivity;
import com.familyfinance.domain.entity.FamilyInvitation;
import com.familyfinance.domain.entity.User;
import com.familyfinance.dto.family.FamilyActivityDTO;
import com.familyfinance.dto.family.FamilyDTO;
import com.familyfinance.dto.family.FamilyMemberDTO;
import com.familyfinance.dto.family.InvitationDTO;
import com.familyfinance.dto.gmail.UserRefDTO;
import com.familyfinance.repository.UserRepo;
import org.mapstruct.AfterMapping;
import org.mapstruct.Builder;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.Map;
import java.util.UUID;

/** 010 (Nguyên tắc IV): DTO gia đình / thành viên / lời mời / nhật ký. Giá trị phụ do service truyền qua @Context. */
@Mapper(componentModel = "spring", builder = @Builder(disableBuilder = true))
public interface FamilyMapper {

    /** Số liệu phụ của gia đình do service tính. */
    record FamilyStats(long memberCount, String myRole, Integer pendingInvitationCount) {
    }

    /** Giá trị phụ của lời mời: trạng thái hiệu lực (EXPIRED tính khi đọc) và người tạo. */
    record InvitationView(String effectiveStatus, UserRefDTO createdBy) {
    }

    /* ----------------------------- Gia đình ----------------------------- */

    /** Gia đình kèm số thành viên và vai trò của người xem. */
    @Mapping(target = "memberCount", ignore = true)
    @Mapping(target = "myRole", ignore = true)
    @Mapping(target = "pendingInvitationCount", ignore = true)
    FamilyDTO toDto(Family family, @Context FamilyStats stats);

    /** Gán các số liệu tính ngoài entity. */
    @AfterMapping
    default void fillFamily(@MappingTarget FamilyDTO dto, @Context FamilyStats stats) {
        dto.setMemberCount(stats.memberCount());
        dto.setMyRole(stats.myRole());
        dto.setPendingInvitationCount(stats.pendingInvitationCount());
    }

    /* ----------------------------- Thành viên ----------------------------- */

    /** Thành viên, đánh dấu người đang xem. */
    @Mapping(target = "userId", source = "id")
    @Mapping(target = "displayName", expression = "java(user.effectiveName())")
    @Mapping(target = "joinedAt", source = "familyJoinedAt")
    @Mapping(target = "me", ignore = true)
    FamilyMemberDTO toMemberDto(User user, @Context UUID currentUserId);

    /** Gán tên hiển thị và cờ "là tôi". */
    @AfterMapping
    default void fillMember(User user, @MappingTarget FamilyMemberDTO dto, @Context UUID currentUserId) {
        dto.setMe(user.getId().equals(currentUserId));
    }

    /* ----------------------------- Lời mời ----------------------------- */

    /** Lời mời kèm liên kết và người tạo. */
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "code", expression = "java(invitation.getCode() == null ? null : invitation.getCode().trim())")
    InvitationDTO toInvitationDto(FamilyInvitation invitation, @Context InvitationView view);

    /** Gán các trường tính ngoài entity của lời mời. */
    @AfterMapping
    default void fillInvitation(@MappingTarget InvitationDTO dto, @Context InvitationView view) {
        dto.setStatus(view.effectiveStatus());
        dto.setCreatedBy(view.createdBy());
    }

    /* ----------------------------- Nhật ký ----------------------------- */

    /** Một mục nhật ký gia đình. */
    @Mapping(target = "type", expression = "java(activity.getType().name())")
    @Mapping(target = "actor", ignore = true)
    @Mapping(target = "target", ignore = true)
    FamilyActivityDTO toActivityDto(FamilyActivity activity, @Context Map<UUID, UserRepo.UserDisplayRef> refs);

    /** Gán tên người làm và người bị tác động. */
    @AfterMapping
    default void fillActivity(FamilyActivity a, @MappingTarget FamilyActivityDTO dto,
                              @Context Map<UUID, UserRepo.UserDisplayRef> refs) {
        dto.setActor(userRef(a.getActorUserId(), refs));
        dto.setTarget(userRef(a.getTargetUserId(), refs));
    }

    /**
     * Tham chiếu người dùng; formerMember chỉ có (true) khi người đó đã rời / bị xóa khỏi gia đình (FR-029).
     * Không tra được (hiếm: tài khoản đã bị xóa) → chỉ có id, đánh dấu đã rời.
     */
    static UserRefDTO userRef(UUID id, Map<UUID, UserRepo.UserDisplayRef> refs) {
        if (id == null) {
            return null;
        }
        UserRefDTO ref = UserRefDTO.of(id, refs);
        return ref != null ? ref : new UserRefDTO(id, null, null, Boolean.TRUE);
    }
}
