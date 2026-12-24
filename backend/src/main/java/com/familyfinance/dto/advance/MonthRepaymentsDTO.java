package com.familyfinance.dto.advance;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 011 contracts/api.md §B.4: mỗi giao dịch đi vào tài khoản tạm ứng trong tháng đã trả cho những khoản nào (FR-020). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MonthRepaymentsDTO {

    private String month;

    private Map<UUID, TxAllocations> byTransaction;

    /** Các khoản ứng mà một giao dịch hoàn trả đã trả. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TxAllocations {
        private UUID advanceAccountId;
        private List<Allocation> allocations;
        private long unallocated;
    }

    /** Số tiền trả cho một khoản ứng. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Allocation {
        private String itemType;
        private UUID itemId;
        private LocalDate date;
        private String description;
        private long amount;
        /** SELECTED | AUTO */
        private String kind;
    }
}
