package com.familyfinance.dto;

import lombok.Data;

/**
 * Dòng tiền của một tháng từ fn_month_flow (008, contracts/api.md §D) — công thức chung của dashboard và
 * tiêu đề trang Chi tiết tháng (research R4).
 */
@Data
public class MonthFlowDTO {
    private long income;
    private long expense;
    private long expenseFixed;
    private long expenseManual;
    private long debtPayment;
    private long advanceRepay;
    private long allocation;
    private long allocationFund;
    private long allocationSavings;
    private long withdrawal;
    private long netAllocation;
    private long remaining;
    private long creditPurchases;
    private long remainingAfterCredit;
    private long loanInterest;

    /** Từ một dòng của AnalyticsRepo.monthFlow (thứ tự cột của fn_month_flow). */
    public static MonthFlowDTO fromRow(Object[] r) {
        MonthFlowDTO d = new MonthFlowDTO();
        d.setIncome(n(r[1]));
        d.setExpenseFixed(n(r[2]));
        d.setExpenseManual(n(r[3]));
        d.setDebtPayment(n(r[4]));
        d.setAdvanceRepay(n(r[5]));
        d.setExpense(n(r[6]));
        d.setAllocationFund(n(r[7]));
        d.setAllocationSavings(n(r[8]));
        d.setAllocation(n(r[9]));
        d.setWithdrawal(n(r[10]));
        d.setNetAllocation(n(r[11]));
        d.setRemaining(n(r[12]));
        d.setCreditPurchases(n(r[13]));
        d.setRemainingAfterCredit(n(r[14]));
        d.setLoanInterest(n(r[15]));
        return d;
    }

    /** Đọc số từ kết quả truy vấn, null tính là 0. */
    private static long n(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }
}
