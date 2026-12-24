package com.familyfinance.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** POST /api/funds/movements: một hoặc nhiều dòng (phân bổ ban đầu) trong một lô. */
@Data
public class FundMovementRequest {
    @NotNull(message = "Chọn tài khoản chứa quỹ")
    private UUID accountId;

    private LocalDate date;
    private String note;

    @NotEmpty(message = "Chưa có dòng phân bổ nào")
    @Valid
    private List<Line> lines;

    private String requestId;

    /** Một dòng chuyển tiền giữa hai quỹ. */
    @Data
    public static class Line {
        /** null = từ phần chưa phân bổ. */
        private UUID fromFundId;
        /** null = về phần chưa phân bổ. */
        private UUID toFundId;

        @NotNull(message = "Số tiền là bắt buộc")
        @Positive(message = "Số tiền phải > 0")
        private Long amount;
    }
}
