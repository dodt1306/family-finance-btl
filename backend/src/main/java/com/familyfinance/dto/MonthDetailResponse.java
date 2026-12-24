package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.UUID;

/** Chi tiết một tháng: tổng hợp, giao dịch và cảnh báo. */
@Data
@AllArgsConstructor
public class MonthDetailResponse {

    private String month;
    private String status;

    private Summary summary;
    private List<TransactionItem> transactions;
    private List<Warning> warnings;

    /* ================= SUMMARY ================= */

    /** Số tổng hợp của tháng. */
    @Data
    @AllArgsConstructor
    public static class Summary {
        private long income;
        private long expense;
        /** Tổng phân bổ (tiền dùng được -> quỹ/tiết kiệm). Không còn gồm chuyển khoản nội bộ. */
        private long transfer;
        /** Phần chuyển từ tháng trước, có dấu: dương = dư, âm = thiếu. */
        private long carryOverFromPrev;
        private long spendable;

        /* ===== Bổ sung (002-insert-only-ledger) ===== */
        private long allocation;
        private long withdrawal;
        private long adjustmentNet;
        private String periodStatus;

        /* ===== Bổ sung (003): chỉ hiển thị, KHÔNG tính vào thu/chi/tiền có thể chi ===== */
        /** Tổng tiền đơn mua trả sau phát sinh trong tháng (đang gắn khoản nợ). */
        private long creditPurchases;
        /** Số đơn mua trả sau phát sinh trong tháng (đang gắn khoản nợ). */
        private long creditPurchaseCount;

        /* ===== Bổ sung (004): một phần của expense, KHÔNG cộng thêm vào thu/chi ===== */
        /** "Trong đó lãi vay": Σ lãi vay đã trả có tháng hạch toán = tháng này (đã trừ phần hủy / sửa). */
        private long loanInterest;

        /* ===== Bổ sung (008): dòng tiền theo công thức chung fn_month_flow — tiêu đề trang đọc từ đây ===== */
        private MonthFlowDTO flow;
    }

    /* ================= RAW TRANSACTION ================= */

    /** Một giao dịch trong tháng. */
    @Data
    @AllArgsConstructor
    public static class TransactionItem {
        private UUID id;
        private String date;
        private String type;
        private String source;
        private long amount;
        private String name;

        private UUID fromAccount;
        private UUID toAccount;
        private UUID fundId;
        private UUID liabilityId;

        /** Phiên bản hiện tại (gửi lại làm expectedVersion khi sửa). */
        private Integer version;

        /** ACTIVE | VOIDED (VOIDED chỉ xuất hiện khi gọi với includeVoided=true). */
        private String status;

        /** Thời điểm hủy (ISO-8601) và tên người hủy; chỉ có với giao dịch VOIDED (FR-005, US1/AC3). */
        private String voidedAt;
        private String voidedBy;
    }

    /* ================= WARNING ================= */

    /** Một cảnh báo của tháng. */
    @Data
    @AllArgsConstructor
    public static class Warning {
        private String code;
        private String message;
    }
}
