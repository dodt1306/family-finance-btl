package com.familyfinance.dto;

import com.familyfinance.domain.entity.Fund;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/** Số liệu tổng hợp tháng cho trang Dashboard. */
@Data
@AllArgsConstructor
public class DashboardResponse {

    private Long totalIncome;
    private Long totalExpense;
    private Long totalAllocation;
    private Long carryOverFromPrev;
    private Long spendable;
    private List<Fund> funds;
}
