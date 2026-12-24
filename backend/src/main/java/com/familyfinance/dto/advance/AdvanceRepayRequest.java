package com.familyfinance.dto.advance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** 011 contracts/api.md §B.3: POST /api/advances/{accountId}/repay. */
@Data
public class AdvanceRepayRequest {

    /** Chống ghi trùng khi bấm hai lần / gửi lại (FR-013). */
    @NotBlank
    @Size(max = 100)
    private String requestId;

    @NotNull
    private UUID fromAccountId;

    /** Ngày hoàn trả; tháng hạch toán = tháng của ngày này (research R8). */
    @NotNull
    private LocalDate date;

    @Size(max = 255)
    private String note;

    @NotNull
    @Size(min = 1, max = 500)
    @Valid
    private List<RepayLine> lines;
}
