package com.familyfinance.ledger;

import com.familyfinance.dto.AccountLedgerPageDTO;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 US2 (T040): lịch sử tài khoản có số dư sau dòng; chuyển tiền không đổi thu / chi. */
class AccountLedgerIT extends AbstractLedgerIT {

    @Autowired
    AccountService accountService;

    @Autowired
    TransactionService transactionService;

    private static final String MONTH = YearMonth.now().toString();

    @Test
    void ledger_newestFirst_withRunningBalance_andReversal() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chi tiêu");
        UUID fund = newAccount(fam, "FUND", "Quỹ chung");

        transactionService.save(TxFactory.income(cash, 10_000_000L, MONTH));
        TransactionResponse exp = transactionService.save(TxFactory.expense(cash, 1_000_000L, MONTH));
        transactionService.save(TxFactory.transfer(cash, fund, 2_000_000L, MONTH));
        transactionService.delete(exp.getId(), exp.getVersion());

        AccountLedgerPageDTO page = accountService.ledger(cash, null, null, 0, 50);
        assertThat(page.getBalance()).isEqualTo(8_000_000L);
        assertThat(page.getTotalItems()).isEqualTo(4);
        assertThat(page.getItems().get(0).getBalanceAfter()).isEqualTo(ledgerBalance(cash));
        assertThat(page.getItems()).extracting(AccountLedgerPageDTO.Line::getKind).contains("REVERSAL");
        assertThat(page.getTotalIn() - page.getTotalOut()).isEqualTo(8_000_000L);
        assertThat(page.getItems()).filteredOn(l -> "TRANSFER".equals(l.getType()))
                .extracting(AccountLedgerPageDTO.Line::getCounterAccountName).containsExactly("Quỹ chung");

        // US2/AC6: dòng hiệu lực mang giao dịch để sửa / hủy; dòng đã hủy và dòng đảo thì không.
        assertThat(page.getItems()).filteredOn(l -> "TRANSFER".equals(l.getType()))
                .allSatisfy(l -> {
                    assertThat(l.getTransaction()).isNotNull();
                    assertThat(l.getTransaction().isLocked()).isFalse();
                    assertThat(l.getTransaction().getAmount()).isEqualTo(2_000_000L);
                });
        assertThat(page.getItems()).filteredOn(l -> exp.getId().equals(l.getTransactionId()))
                .allSatisfy(l -> assertThat(l.getTransaction()).isNull());

        // Lọc theo tháng hạch toán: khớp vào / ra tháng của danh sách (monthFlows).
        AccountLedgerPageDTO byMonth = accountService.ledger(cash, MONTH, null, null, 0, 50);
        assertThat(byMonth.getTotalItems()).isEqualTo(4);
        assertThat(accountService.ledger(cash, "2000-01", null, null, 0, 50).getTotalItems()).isZero();

        // Phân trang.
        AccountLedgerPageDTO p2 = accountService.ledger(cash, null, null, 1, 2);
        assertThat(p2.getItems()).hasSize(2);
        assertThat(p2.getTotalItems()).isEqualTo(4);

        // Lọc khoảng ngày rỗng: tổng 0, số dư sau dòng vẫn tính trên toàn bộ lịch sử.
        AccountLedgerPageDTO none = accountService.ledger(cash, LocalDate.of(2000, 1, 1), LocalDate.of(2000, 1, 2), 0, 50);
        assertThat(none.getTotalItems()).isZero();
        assertThat(none.getBalance()).isEqualTo(8_000_000L);
    }

    @Test
    void transfer_doesNotChangeIncomeOrExpense_andRejectsNegative() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chi tiêu");
        UUID fund = newAccount(fam, "FUND", "Quỹ chung");
        transactionService.save(TxFactory.income(cash, 5_000_000L, MONTH));
        long income = jdbc.queryForObject("SELECT income FROM fn_month_summary(?, ?)", Long.class, fam, MONTH);
        long expense = monthExpense(fam, MONTH);

        transactionService.save(TxFactory.transfer(cash, fund, 3_000_000L, MONTH));
        assertThat(ledgerBalance(cash)).isEqualTo(2_000_000L);
        assertThat(ledgerBalance(fund)).isEqualTo(3_000_000L);
        assertThat(jdbc.queryForObject("SELECT income FROM fn_month_summary(?, ?)", Long.class, fam, MONTH))
                .isEqualTo(income);
        assertThat(monthExpense(fam, MONTH)).isEqualTo(expense);

        assertThat(errorCode(() -> transactionService.save(TxFactory.transfer(cash, fund, 9_000_000L, MONTH))))
                .isEqualTo("NEGATIVE_BALANCE");
        assertThat(errorCode(() -> transactionService.save(TxFactory.transfer(cash, cash, 1_000L, MONTH))))
                .isEqualTo("SAME_ACCOUNT");
    }
}
