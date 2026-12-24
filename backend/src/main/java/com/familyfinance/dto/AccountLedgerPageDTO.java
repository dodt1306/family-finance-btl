package com.familyfinance.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GET /api/accounts/{id}/ledger (contracts §B). */
@Data
public class AccountLedgerPageDTO {
    private UUID accountId;
    private long balance;
    private LocalDate from;
    private LocalDate to;
    private long totalIn;
    private long totalOut;
    private int page;
    private int size;
    private long totalItems;
    private List<Line> items = new ArrayList<>();

    /** Một dòng sổ cái của tài khoản. */
    @Data
    public static class Line {
        private UUID entryId;
        private UUID transactionId;
        private LocalDate date;
        /** ORIGINAL | REVERSAL | REPLACEMENT | ADJUSTMENT | OPENING. */
        private String kind;
        /** INCOME | EXPENSE | TRANSFER | OPENING. */
        private String type;
        private String note;
        private UUID fundId;
        private String fundName;
        private String counterAccountName;
        @JsonProperty("in")
        private long inAmount;
        @JsonProperty("out")
        private long outAmount;
        private long balanceAfter;

        /**
         * Giao dịch hiện tại của dòng (007 US2/AC6) để sửa / hủy / điều chỉnh từ lịch sử. Chỉ có khi dòng là bút
         * toán đang hiệu lực (effective) của một giao dịch còn ACTIVE.
         */
        private TxRef transaction;
    }

    /** Giao dịch hiện hành phía sau dòng sổ cái. */
    @Data
    public static class TxRef {
        private UUID id;
        private Integer version;
        private String type;
        private long amount;
        private LocalDate date;
        private String closingMonth;
        private UUID accountFrom;
        private UUID accountTo;
        private UUID fundId;
        private UUID liabilityId;
        private String ownerType;
        private String note;
        /** Tháng hạch toán đã chốt: chỉ điều chỉnh được, không sửa / hủy trực tiếp. */
        private boolean locked;
        /** Thuộc nhóm trả nợ vay (004) hoặc gắn khoản nợ: sửa / hủy ở trang Khoản vay. */
        private boolean debtPayment;
    }
}
