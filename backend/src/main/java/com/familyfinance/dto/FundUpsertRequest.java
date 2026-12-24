package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.FundType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

/** POST /api/funds (accountId bắt buộc) và PUT /api/funds/{id} (version bắt buộc). */
@Data
public class FundUpsertRequest {
    @NotBlank(message = "Tên quỹ là bắt buộc")
    @Size(max = 120, message = "Tên tối đa 120 ký tự")
    private String name;

    @NotNull(message = "Loại quỹ là bắt buộc")
    private FundType type;

    private UUID accountId;

    @Positive(message = "Mục tiêu phải > 0")
    private Long targetAmount;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private Integer version;
}
