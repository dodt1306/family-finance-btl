package com.familyfinance.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 007: body chỉ mang phiên bản đang sửa (đóng / mở lại / khóa quỹ...). */
@Data
public class VersionRequest {
    @NotNull(message = "Thiếu phiên bản dữ liệu")
    private Integer version;
}
