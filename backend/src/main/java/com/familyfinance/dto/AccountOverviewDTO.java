package com.familyfinance.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

/** GET /api/accounts/overview (contracts §B). */
@Data
public class AccountOverviewDTO {
    private String month;
    private long totalAssets;
    private long totalAdvance;
    private long totalDebt;
    private long netWorth;
    private List<Group> groups = new ArrayList<>();

    /** Một nhóm tài khoản và tổng số dư của nhóm. */
    @Data
    public static class Group {
        private String type;
        private String label;
        private long total;
        private List<Item> accounts = new ArrayList<>();
    }

    /** Một tài khoản trong nhóm, kèm số liệu tháng. */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Item extends AccountResponse {
        private long monthIn;
        private long monthOut;
        private SavingsInfoDTO savings;
    }
}
