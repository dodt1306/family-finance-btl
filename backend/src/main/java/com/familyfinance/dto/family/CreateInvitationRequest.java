package com.familyfinance.dto.family;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

/** 010 contracts §C.5, FR-019: vai trò người được mời sẽ nhận (mặc định MEMBER) + ghi chú ≤ 60 ký tự. */
@Data
public class CreateInvitationRequest {

    @Pattern(regexp = "ADMIN|MEMBER", message = "Vai trò không hợp lệ")
    private String role;

    @Size(max = 60, message = "Ghi chú tối đa 60 ký tự")
    private String note;

    private UUID requestId;
}
