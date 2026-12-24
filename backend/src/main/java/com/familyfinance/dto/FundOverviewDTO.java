package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.FundType;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GET /api/funds/overview (contracts §C). */
@Data
public class FundOverviewDTO {
    private List<AccountGroup> accounts = new ArrayList<>();

    /** Các quỹ trong cùng một tài khoản. */
    @Data
    public static class AccountGroup {
        private UUID accountId;
        private String accountName;
        private String accountType;
        private long accountBalance;
        private long allocated;
        private long unallocated;
        private List<Item> funds = new ArrayList<>();
    }

    /** Một quỹ kèm số dư, số đã chi trong tháng và tiến độ so với mục tiêu. */
    @Data
    public static class Item {
        private UUID id;
        private String name;
        private FundType type;
        private long balance;
        private long monthSpent;
        private Long targetAmount;
        private Double progressPct;
        private boolean locked;
        private boolean closed;
        private String note;
        private Integer version;
    }
}
