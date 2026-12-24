package com.familyfinance.dto.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Người cập nhật cấu hình (008). 010: formerMember = true khi người đó đã rời gia đình (chỉ thêm trường). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserRef {
    private UUID id;
    private String name;
    private Boolean formerMember;

    /** Người dùng đang là thành viên (không có cờ đã rời gia đình). */
    public UserRef(UUID id, String name) {
        this(id, name, null);
    }
}
