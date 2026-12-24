package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthSummaryService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** US2 / T033: tiền vào, tiền ra, tiền có thể chi theo nhóm tài khoản. */
class MonthSummaryIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    MonthSummaryService summary;

    @Autowired
    LiabilityService liabilityService;

    @Test
    void sc003_internalTransferDoesNotReduceSpendable() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID insurance = newAccount(fam, "FUND", "Quỹ bảo hiểm");

        tx.save(TxFactory.income(salary, 40_000_000, M));
        tx.save(TxFactory.transfer(salary, cash, 17_000_000, M));   // nội bộ
        tx.save(TxFactory.transfer(cash, insurance, 2_000_000, M)); // phân bổ
        tx.save(TxFactory.expense(cash, 1_000_000, M));

        MonthSummaryDTO s = summary.summary(fam, M);
        assertThat(s.income()).isEqualTo(40_000_000);
        assertThat(s.expense()).isEqualTo(1_000_000);
        assertThat(s.allocation()).isEqualTo(2_000_000);
        assertThat(s.withdrawal()).isZero();
        assertThat(s.spendable()).isEqualTo(37_000_000);

        // Chi từ quỹ: chi tăng, rút quỹ tăng, tiền có thể chi không đổi
        tx.save(TxFactory.expense(insurance, 500_000, M));
        MonthSummaryDTO s2 = summary.summary(fam, M);
        assertThat(s2.expense()).isEqualTo(1_500_000);
        assertThat(s2.withdrawal()).isEqualTo(500_000);
        assertThat(s2.spendable()).isEqualTo(37_000_000);
    }

    @Test
    void incomeIntoReserve_isAlsoAllocation_andAdvanceRepayIsInternal() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID savings = newAccount(fam, "SAVINGS", "Tiết kiệm");
        UUID advance = newAccount(fam, "ADVANCE", "Ứng trước");

        tx.save(TxFactory.income(cash, 1_000, M));
        tx.save(TxFactory.income(savings, 300, M));
        tx.save(TxFactory.expense(advance, 200, M));               // chi do người khác ứng
        tx.save(TxFactory.transfer(cash, advance, 200, M));        // hoàn trả ứng trước: nội bộ

        MonthSummaryDTO s = summary.summary(fam, M);
        assertThat(s.income()).isEqualTo(1_300);
        assertThat(s.allocation()).isEqualTo(300);
        assertThat(s.expense()).isEqualTo(200);
        assertThat(s.spendable()).isEqualTo(800);
    }

    @Test
    void voidedTransactions_cancelOut() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");

        tx.save(TxFactory.income(cash, 1_000, M));
        TransactionResponse e = tx.save(TxFactory.expense(cash, 300, M));
        tx.save(TxFactory.edit(e, 400));
        TransactionResponse gone = tx.save(TxFactory.expense(cash, 50, M));
        tx.delete(gone.getId(), null);

        MonthSummaryDTO s = summary.summary(fam, M);
        assertThat(s.expense()).isEqualTo(400);
        assertThat(s.spendable()).isEqualTo(600);
    }

    /** T086 / US2 AS5 / FR-010: khoản trả nợ tính vào tổng chi, không vào phân bổ. */
    @Test
    void debtRepayment_countsAsExpense_notAllocation() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID liability = newLiability(fam, 20_000_000);
        tx.save(TxFactory.income(cash, 10_000_000, M));

        liabilityService.pay(liability, payRequest(fam, cash, 5_000_000, M));

        MonthSummaryDTO s = summary.summary(fam, M);
        assertThat(s.expense()).isEqualTo(5_000_000);
        assertThat(s.allocation()).isZero();
        assertThat(s.spendable()).isEqualTo(5_000_000);
    }

    @Test
    void openingEntries_areNotIncome() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        jdbc.queryForObject(
                "SELECT fn_post_entry(?, NULL, NULL, 'OPENING', NULL, NULL, 'OPENING', DATE '2026-12-01', ?, 5000, "
                        + "NULL, ?, NULL, NULL, NULL, NULL, 'MIGRATION', 'Đầu kỳ', 'test', NULL, NULL)",
                UUID.class, fam, M, cash);

        MonthSummaryDTO s = summary.summary(fam, M);
        assertThat(s.income()).isZero();
        assertThat(s.spendable()).isZero();
        assertThat(balance(cash)).isEqualTo(5_000);
    }
}
