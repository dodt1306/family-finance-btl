package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 T026: trigger chặn chi vào quỹ khóa / quỹ đóng, mọi bút toán vào tài khoản đóng. */
class FundGuardIT extends AbstractLedgerIT {

    @Autowired
    TransactionService transactionService;

    static final String MONTH = YearMonth.now().toString();

    TransactionRequest fundExpense(UUID fund, long amount) {
        TransactionRequest r = TxFactory.expense(null, amount, MONTH);
        r.setFundId(fund);
        return r;
    }

    @Test
    void lockedFund_blocksNewAndEditedExpenses_allowsDepositAndVoid() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chi tiêu");
        UUID acc = newAccount(fam, "FUND", "Quỹ");
        transactionService.save(TxFactory.income(acc, 5_000_000L, MONTH));
        transactionService.save(TxFactory.income(cash, 5_000_000L, MONTH));
        UUID f = newFund(fam, acc);
        TransactionResponse old = transactionService.save(fundExpense(f, 100_000L));

        jdbc.update("UPDATE funds SET locked = true WHERE id = ?", f);

        // (a) chi mới và sửa khoản chi cũ bị chặn.
        assertThat(errorCode(() -> transactionService.save(fundExpense(f, 1_000L)))).isEqualTo("FUND_LOCKED");
        TransactionRequest edit = TxFactory.edit(old, 200_000L);
        edit.setFundId(f);   // form sửa giữ nguyên quỹ của khoản chi
        assertThat(errorCode(() -> transactionService.save(edit))).isEqualTo("FUND_LOCKED");

        // (b) nạp vào quỹ khóa vẫn được.
        TransactionRequest deposit = TxFactory.transfer(cash, null, 1_000_000L, MONTH);
        deposit.setFundId(f);
        transactionService.save(deposit);

        // hủy khoản chi cũ (REVERSAL) vẫn được.
        transactionService.delete(old.getId(), old.getVersion());
    }

    @Test
    void closedFund_andClosedAccount_blocked() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID acc = newAccount(fam, "FUND", "Quỹ");
        UUID cash = newAccount(fam, "CASH", "Ví");
        transactionService.save(TxFactory.income(acc, 1_000_000L, MONTH));
        TransactionResponse inc = transactionService.save(TxFactory.income(cash, 1_000L, MONTH));
        UUID f = newFund(fam, acc);

        jdbc.update("UPDATE funds SET closed_at = now() WHERE id = ?", f);
        assertThat(errorCode(() -> transactionService.save(fundExpense(f, 1_000L)))).isEqualTo("FUND_CLOSED");

        // (d) tài khoản đóng: chặn cả bút toán đảo.
        jdbc.update("UPDATE accounts SET closed_at = now() WHERE id = ?", cash);
        assertThat(errorCode(() -> transactionService.save(TxFactory.income(cash, 1_000L, MONTH))))
                .isEqualTo("ACCOUNT_CLOSED");
        assertThat(errorCode(() -> transactionService.delete(inc.getId(), inc.getVersion())))
                .isEqualTo("ACCOUNT_CLOSED");
    }
}
