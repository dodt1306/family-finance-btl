package com.familyfinance.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GET /api/funds/{id}/history (contracts §C). */
@Data
public class FundHistoryDTO {
    private UUID fundId;
    private long balance;
    private int page;
    private int size;
    private long totalItems;
    private List<Line> items = new ArrayList<>();

    /** Một dòng lịch sử của quỹ. */
    @Data
    public static class Line {
        private LocalDate date;
        /** LEDGER | MOVEMENT. */
        private String source;
        private String kind;
        private String note;
        @JsonProperty("in")
        private long inAmount;
        @JsonProperty("out")
        private long outAmount;
        private long balanceAfter;
        private UUID transactionId;
        private UUID batchId;
        /** Quỹ đối ứng của dòng phân bổ; null = "Chưa phân bổ". */
        private String counterFundName;
        /** Lô phân bổ còn hủy được (chưa hủy, tháng còn mở). */
        private boolean reversible;
    }
}
