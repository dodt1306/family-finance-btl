package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.AccountCreateRequest;
import com.familyfinance.dto.SavingsDetailRequest;
import com.familyfinance.dto.SettleSavingsRequest;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.SavingsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 US5 (T083): tất toán sổ tiết kiệm trong một transaction. */
class SavingsSettlementIT extends AbstractLedgerIT {

    @Autowired
    AccountService accountService;

    @Autowired
    SavingsService savingsService;

    static final String MONTH = YearMonth.now().toString();

    UUID account(String name, AccountType type, long opening) {
        AccountCreateRequest r = new AccountCreateRequest();
        r.setName(name);
        r.setType(type);
        r.setOpeningBalance(opening);
        return accountService.create(r).getId();
    }

    SettleSavingsRequest settle(long interest, UUID target, String rid) {
        SettleSavingsRequest r = new SettleSavingsRequest();
        r.setInterest(interest);
        r.setTargetAccountId(target);
        r.setRequestId(rid);
        return r;
    }

    long income(UUID fam) {
        return jdbc.queryForObject("SELECT income FROM fn_month_summary(?, ?)", Long.class, fam, MONTH);
    }

    @Test
    void settle_recordsInterestTransfersAllAndCloses() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID sav = account("Sổ 100tr", AccountType.SAVINGS, 100_000_000L);
        UUID cash = account("Chi tiêu", AccountType.CASH, 0L);
        long incomeBefore = income(fam);

        var res = savingsService.settle(sav, settle(2_506_849L, cash, "s-1"));
        assertThat(res.getInterestTransactionId()).isNotNull();
        assertThat(res.getAccount().isClosed()).isTrue();
        assertThat(income(fam)).isEqualTo(incomeBefore + 2_506_849L);
        assertThat(ledgerBalance(cash)).isEqualTo(102_506_849L);
        assertThat(ledgerBalance(sav)).isZero();

        // Gửi lại cùng requestId: không ghi thêm.
        savingsService.settle(sav, settle(2_506_849L, cash, "s-1"));
        assertThat(ledgerBalance(cash)).isEqualTo(102_506_849L);
        assertReconciled(fam);
    }

    @Test
    void settle_zeroInterest_onlyTransfer() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID sav = account("Sổ", AccountType.SAVINGS, 5_000_000L);
        UUID cash = account("Ví", AccountType.CASH, 0L);
        var res = savingsService.settle(sav, settle(0L, cash, "s-2"));
        assertThat(res.getInterestTransactionId()).isNull();
        assertThat(res.getTransferTransactionId()).isNotNull();
        assertThat(ledgerBalance(cash)).isEqualTo(5_000_000L);
    }

    @Test
    void settle_failures_writeNothing() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID sav = account("Sổ", AccountType.SAVINGS, 5_000_000L);
        UUID cash = account("Ví", AccountType.CASH, 0L);
        UUID closed = account("Đóng", AccountType.CASH, 0L);
        jdbc.update("UPDATE accounts SET closed_at = now() WHERE id = ?", closed);

        assertThat(errorCode(() -> savingsService.settle(sav, settle(1_000L, closed, "s-3")))).isEqualTo("ACCOUNT_CLOSED");
        assertThat(errorCode(() -> savingsService.settle(cash, settle(0L, sav, "s-4")))).isEqualTo("ACCOUNT_NOT_SAVINGS");
        assertThat(errorCode(() -> savingsService.settle(sav, settle(0L, sav, "s-5")))).isEqualTo("SAME_ACCOUNT");

        newFund(fam, sav);
        assertThat(errorCode(() -> savingsService.settle(sav, settle(1_000L, cash, "s-6"))))
                .isEqualTo("ACCOUNT_HAS_OPEN_FUNDS");
        assertThat(ledgerBalance(sav)).isEqualTo(5_000_000L);
        assertThat(ledgerBalance(cash)).isZero();
    }

    @Test
    void savingsInfo_inOverview() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID sav = account("Sổ", AccountType.SAVINGS, 100_000_000L);
        SavingsDetailRequest r = new SavingsDetailRequest();
        r.setDepositNo("535371814");
        r.setDepositDate(LocalDate.of(2026, 6, 1));
        r.setTermMonths(6);
        r.setAnnualRate(new BigDecimal("5"));
        var info = accountService.saveSavings(sav, r);
        assertThat(info.getMaturityDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(info.getExpectedInterest()).isEqualTo(2_506_849L);

        // Sửa với phiên bản cũ -> xung đột.
        r.setVersion(info.getVersion() + 5);
        assertThat(errorCode(() -> accountService.saveSavings(sav, r))).isEqualTo("ACCOUNT_VERSION_CONFLICT");

        UUID cash = account("Ví", AccountType.CASH, 0L);
        assertThat(errorCode(() -> accountService.saveSavings(cash, new SavingsDetailRequest())))
                .isEqualTo("ACCOUNT_NOT_SAVINGS");

        var item = accountService.overview(null, false).getGroups().stream()
                .flatMap(g -> g.getAccounts().stream()).filter(a -> a.getId().equals(sav)).findFirst().orElseThrow();
        assertThat(item.getSavings().getDepositNo()).isEqualTo("535371814");
    }
}
