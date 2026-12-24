package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.AccountType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * POST /api/accounts. Body cũ {name, type} (và các trường cũ khác, bị bỏ qua) vẫn hợp lệ.
 * openingBalance khác 0 ghi bút toán OPENING (không tính thu / chi).
 */
@Data
public class AccountCreateRequest {
    @NotBlank(message = "Tên tài khoản là bắt buộc")
    @Size(max = 120, message = "Tên tối đa 120 ký tự")
    private String name;

    @NotNull(message = "Loại tài khoản là bắt buộc")
    private AccountType type;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private Long openingBalance;
    private LocalDate openingDate;
    private String requestId;
}
