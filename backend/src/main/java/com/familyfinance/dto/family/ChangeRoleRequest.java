package com.familyfinance.dto.family;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** 010 contracts §C.4: vai trò mới của thành viên. */
@Data
public class ChangeRoleRequest {

    @NotNull(message = "Vui lòng chọn vai trò")
    @Pattern(regexp = "ADMIN|MEMBER", message = "Vai trò không hợp lệ")
    private String role;
}
