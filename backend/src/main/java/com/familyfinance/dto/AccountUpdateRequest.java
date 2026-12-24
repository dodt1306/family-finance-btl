package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.AccountType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Yêu cầu sửa tài khoản, kèm version để phát hiện sửa đồng thời. */
@Data
public class AccountUpdateRequest {
    @NotBlank(message = "Tên tài khoản là bắt buộc")
    @Size(max = 120, message = "Tên tối đa 120 ký tự")
    private String name;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    /** Tùy chọn; bị từ chối (ACCOUNT_TYPE_LOCKED) khi tài khoản đã có giao dịch. */
    private AccountType type;

    @NotNull(message = "Thiếu phiên bản dữ liệu")
    private Integer version;
}
