package com.familyfinance.dto.advance;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** 011 contracts/api.md §B.2: các lần hoàn trả đã trả cho một khoản (FR-018). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ItemRepaymentsDTO {

    private AdvanceItemDTO item;

    private List<Repayment> repayments;

    /** Một lần hoàn trả cho khoản ứng. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Repayment {
        private UUID transactionId;
        private LocalDate date;
        private long amount;
        /** SELECTED (người dùng chọn) | AUTO (tự phân bổ cũ nhất trước) */
        private String kind;
        /** null khi tiền vào là số dư ban đầu (OPENING). */
        private AccountName fromAccount;
        /** null với hệ thống / dữ liệu chuyển đổi. */
        private Actor createdBy;
    }

    /** Tài khoản (mã và tên) để hiển thị. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccountName {
        private UUID id;
        private String name;
    }

    /** Người thực hiện. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Actor {
        private UUID id;
        private String displayName;
        private Boolean formerMember;
    }
}
