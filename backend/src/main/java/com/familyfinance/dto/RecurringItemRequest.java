package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.DebtSource;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Tạo / sửa mục cố định (spec 005 FR-003..FR-005, contracts B1). */
@Data
public class RecurringItemRequest {

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotNull
    private RecurringKind kind;

    /** Bắt buộc khi kind = DEBT: trả từ tài khoản (ACCOUNT) hay từ quỹ (FUND). */
    private DebtSource debtSource;

    @NotNull
    private OwnerType ownerType;

    private UUID accountFrom;
    private UUID accountTo;
    private UUID fundId;
    private UUID liabilityId;

    @NotNull
    private RecurringPatternType patternType;

    @Positive
    private Long fixedAmount;

    /** CYCLIC: tháng ứng với vị trí 1 (YYYY-MM). FIXED: bỏ trống. */
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$")
    private String startMonth;

    @Size(max = 12)
    private List<Long> cycleAmounts = new ArrayList<>();

    @NotNull
    @Min(1)
    @Max(31)
    private Integer suggestionDay;

    @Size(max = 500)
    private String note;

    /** Bắt buộc khi sửa (PUT). */
    private Integer version;
}
