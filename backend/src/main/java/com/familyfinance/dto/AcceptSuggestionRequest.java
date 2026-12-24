package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.OwnerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Đồng ý gợi ý; trường bỏ trống lấy theo gợi ý (FR-013, contracts B2). */
@Data
public class AcceptSuggestionRequest {

    @NotNull
    private UUID recurringItemId;

    @NotBlank
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String month;

    @Positive
    private Long amount;

    private LocalDate date;
    private UUID accountFrom;
    private UUID accountTo;
    private UUID fundId;
    private UUID liabilityId;
    private OwnerType ownerType;

    @Size(max = 500)
    private String note;

    /** Mặc định = month; = tháng hiện tại khi tháng của gợi ý đã khóa (research R6). */
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String targetMonth;

    private Integer decisionVersion;

    @NotBlank
    private String requestId;
}
