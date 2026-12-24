package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.dto.MonthFlowDTO;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 008 T024: fn_month_flow — một công thức cho tiền vào / tiền ra / tích lũy / rút / còn lại (data-model §3.1,
 * research R4), và summary.flow của trang Chi tiết tháng đọc đúng hàm này.
 */
class MonthFlowIT extends AbstractLedgerIT {

    private static final String MONTH = "2026-09";

    @Autowired
    TransactionService tx;

    @Autowired
    LiabilityService liabilityService;

    private Map<String, Object> flow(UUID fam, String month) {
        return jdbc.queryForMap("SELECT * FROM fn_month_flow(?, ?, ?)", fam, month, month);
    }

    private static long v(Map<String, Object> row, String col) {
        return ((Number) row.get(col)).longValue();
    }

    private TransactionResponse recurring(TransactionRequest r, UUID itemId) {
        r.setSource(TransactionSource.RECURRING);
        r.setRecurringItemId(itemId);
        return tx.save(r);
    }

    @Test
    void everyBucketFollowsTheSingleFormula() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID bank = newAccount(fam, "BANK", "Ngân hàng");
        UUID savings = newAccount(fam, "SAVINGS", "Sổ 6 tháng");
        UUID fundAcc = newAccount(fam, "FUND", "Quỹ chi tiêu chung");
        UUID advance = newAccount(fam, "ADVANCE", "Tạm ứng");
        UUID fund = newFund(fam, fundAcc);

        tx.save(TxFactory.income(salary, 40_000_000, MONTH));                   // income
        tx.save(TxFactory.income(cash, 5_000_000, MONTH));                      // income
        tx.save(TxFactory.transfer(salary, cash, 20_000_000, MONTH));           // nội bộ: không tính
        tx.save(TxFactory.transfer(cash, bank, 1_000_000, MONTH));              // CASH ↔ BANK: không tính (R4 #2)
        UUID rentItem = recurringItem(fam, "Tiền nhà", "EXPENSE", cash, null, 3_000_000, 1, MONTH);
        recurring(TxFactory.expense(cash, 3_000_000, MONTH), rentItem);         // expense_fixed
        tx.save(TxFactory.expense(cash, 700_000, MONTH));                       // expense_manual
        tx.save(TxFactory.transfer(cash, advance, 400_000, MONTH));             // advance_repay
        TransactionRequest toFund = TxFactory.transfer(cash, fundAcc, 2_000_000, MONTH);
        toFund.setFundId(fund);
        tx.save(toFund);                                                        // allocation_fund
        tx.save(TxFactory.transfer(cash, savings, 4_000_000, MONTH));           // allocation_savings
        tx.save(TxFactory.transfer(salary, savings, 1_500_000, MONTH));         // SALARY → SAVINGS: tích lũy (R4 #3)
        UUID saveItem = recurringItem(fam, "Gửi tiết kiệm", "TRANSFER", cash, savings, 500_000, 1, MONTH);
        recurring(TxFactory.transfer(cash, savings, 500_000, MONTH), saveItem); // khoản cố định vào tiết kiệm (R4 #4)
        tx.save(TxFactory.transfer(savings, cash, 1_200_000, MONTH));           // withdrawal, không vào tích lũy (R4 #1)
        UUID debt = newLiability(fam, 10_000_000);
        liabilityService.pay(debt, payRequest(fam, cash, 900_000, MONTH));      // debt_payment

        Map<String, Object> f = flow(fam, MONTH);
        assertThat(v(f, "income")).isEqualTo(45_000_000);
        assertThat(v(f, "expense_fixed")).isEqualTo(3_000_000);
        assertThat(v(f, "expense_manual")).isEqualTo(700_000);
        assertThat(v(f, "debt_payment")).isEqualTo(900_000);
        assertThat(v(f, "advance_repay")).isEqualTo(400_000);
        assertThat(v(f, "expense")).isEqualTo(3_000_000 + 700_000 + 900_000 + 400_000);
        assertThat(v(f, "allocation_fund")).isEqualTo(2_000_000);
        assertThat(v(f, "allocation_savings")).isEqualTo(4_000_000 + 1_500_000 + 500_000);
        assertThat(v(f, "allocation")).isEqualTo(8_000_000);
        assertThat(v(f, "withdrawal")).isEqualTo(1_200_000);
        assertThat(v(f, "net_allocation")).isEqualTo(8_000_000 - 1_200_000);
        assertThat(v(f, "remaining")).isEqualTo(v(f, "income") - v(f, "expense") - v(f, "allocation"));
        assertThat(v(f, "remaining_after_credit")).isEqualTo(v(f, "remaining"));

        // summary.flow của trang Chi tiết tháng đọc cùng hàm (SC-002)
        MonthFlowDTO dto = monthDetailService.getDetail(fam, MONTH).getSummary().getFlow();
        assertThat(dto.getIncome()).isEqualTo(v(f, "income"));
        assertThat(dto.getExpense()).isEqualTo(v(f, "expense"));
        assertThat(dto.getAllocation()).isEqualTo(v(f, "allocation"));
        assertThat(dto.getRemaining()).isEqualTo(v(f, "remaining"));
        assertThat(dto.getWithdrawal()).isEqualTo(1_200_000);
    }

    @Test
    void voidedAdjustmentAndMigrationAreExcluded_emptyMonthsAreZero_familiesIsolated() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 10_000_000, MONTH));
        TransactionResponse voided = tx.save(TxFactory.expense(cash, 2_000_000, MONTH));
        tx.delete(voided.getId(), voided.getVersion());
        // Giao dịch nguồn MIGRATION (dữ liệu cũ) không thuộc tiêu đề tháng
        TransactionRequest migrated = TxFactory.expense(cash, 300_000, MONTH);
        migrated.setSource(TransactionSource.MIGRATION);
        tx.save(migrated);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM fn_month_flow(?, '2026-07', '2026-09')", fam);
        assertThat(rows).extracting(r -> r.get("month")).containsExactly("2026-07", "2026-08", "2026-09");
        assertThat(v(rows.get(0), "income")).isZero();
        assertThat(v(rows.get(2), "income")).isEqualTo(10_000_000);
        assertThat(v(rows.get(2), "expense")).isZero();

        UUID other = newFamily();
        assertThat(v(flow(other, MONTH), "income")).isZero();
    }

    @Test
    void ownerFilterOnlyCountsThatOwner() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 10_000_000, MONTH));
        setOwner(tx.save(TxFactory.expense(cash, 1_000_000, MONTH)).getId(), "WIFE");
        tx.save(TxFactory.expense(cash, 2_000_000, MONTH));

        Long wifeExpense = jdbc.queryForObject(
                "SELECT expense FROM fn_month_flow(?, ?, ?, ARRAY['WIFE'])", Long.class, fam, MONTH, MONTH);
        assertThat(wifeExpense).isEqualTo(1_000_000);
    }
}
