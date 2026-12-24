package com.familyfinance.dto.gmail;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Người thực hiện (009). 010 (chỉ thêm trường): displayName và formerMember (true = đã rời / bị xóa khỏi gia đình,
 * contracts §A). Hai trường mới vắng khi null.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserRefDTO {
    private UUID userId;
    private String username;
    private String displayName;
    private Boolean formerMember;

    /** Người dùng chỉ có mã và tên đăng nhập. */
    public UserRefDTO(UUID userId, String username) {
        this(userId, username, null, null);
    }

    /**
     * 010: dựng từ kết quả UserRepo.displayRefsInFamily. null khi không có trong gia đình (hiện tại hoặc đã rời).
     * formerMember chỉ có (true) khi người đó đã rời / bị xóa khỏi gia đình.
     */
    public static UserRefDTO of(UUID userId, java.util.Map<UUID, com.familyfinance.repository.UserRepo.UserDisplayRef> refs) {
        if (userId == null || refs == null) {
            return null;
        }
        com.familyfinance.repository.UserRepo.UserDisplayRef r = refs.get(userId);
        if (r == null) {
            return null;
        }
        String display = r.getDisplayName() == null || r.getDisplayName().isBlank() ? r.getUsername() : r.getDisplayName();
        return new UserRefDTO(userId, r.getUsername(), display,
                Boolean.TRUE.equals(r.getCurrentMember()) ? null : Boolean.TRUE);
    }
}
