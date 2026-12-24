package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.AccountCreateRequest;
import com.familyfinance.dto.AccountResponse;
import com.familyfinance.dto.AccountUpdateRequest;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 US1 (T027): tạo kèm số dư ban đầu, sửa, đóng / mở lại / xóa tài khoản. */
class AccountLifecycleIT extends AbstractLedgerIT {

    @Autowired
    AccountService accountService;

    @Autowired
    TransactionService transactionService;

    private static final String MONTH = YearMonth.now().toString();

    private AccountCreateRequest create(String name, AccountType type, Long opening) {
        AccountCreateRequest r = new AccountCreateRequest();
        r.setName(name);
        r.setType(type);
        r.setOpeningBalance(opening);
        return r;
    }

    private long monthIncome(UUID fam) {
        return jdbc.queryForObject("SELECT income FROM fn_month_summary(?, ?)", Long.class, fam, MONTH);
    }

    @Test
    void create_withOpeningBalance_postsOpeningEntryOutsideIncomeExpense() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        long incomeBefore = monthIncome(fam);
        long expenseBefore = monthExpense(fam, MONTH);

        AccountResponse a = accountService.create(create("TK 2027", AccountType.SAVINGS, 50_000_000L));
        assertThat(a.getBalance()).isEqualTo(50_000_000L);
        assertThat(ledgerBalance(a.getId())).isEqualTo(50_000_000L);
        assertThat(jdbc.queryForList("SELECT kind FROM ledger_entries le JOIN ledger_lines ll ON ll.entry_id = le.id "
                + "WHERE ll.account_id = ?", String.class, a.getId())).containsExactly("OPENING");
        assertThat(monthIncome(fam)).isEqualTo(incomeBefore);
        assertThat(monthExpense(fam, MONTH)).isEqualTo(expenseBefore);
        assertReconciled(fam);

        // Gửi lại cùng requestId: không tạo thêm.
        AccountCreateRequest r = create("Ví", AccountType.CASH, 1_000L);
        r.setRequestId("req-1");
        UUID first = accountService.create(r).getId();
        assertThat(accountService.create(r).getId()).isEqualTo(first);
        assertThat(ledgerBalance(first)).isEqualTo(1_000L);
    }

    @Test
    void create_validations() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        accountService.create(create("TK 2027", AccountType.SAVINGS, null));

        assertThat(errorCode(() -> accountService.create(create("tk 2027", AccountType.CASH, null))))
                .isEqualTo("ACCOUNT_NAME_DUPLICATE");
        assertThat(errorCode(() -> accountService.create(create("Âm", AccountType.SAVINGS, -1L))))
                .isEqualTo("AMOUNT_INVALID");
        assertThat(accountService.create(create("Ứng", AccountType.ADVANCE, -500L)).getBalance()).isEqualTo(-500L);

        markClosed(fam, "2026-01");
        AccountCreateRequest closedMonth = create("Cũ", AccountType.CASH, 1_000L);
        closedMonth.setOpeningDate(LocalDate.of(2026, 1, 10));
        assertThat(errorCode(() -> accountService.create(closedMonth))).isEqualTo("PERIOD_CLOSED");
    }

    @Test
    void close_reopen_delete_andVersionConflicts() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        AccountResponse cash = accountService.create(create("Chi tiêu", AccountType.CASH, 0L));
        AccountResponse fund = accountService.create(create("Quỹ chung", AccountType.FUND, 0L));
        AccountResponse withMoney = accountService.create(create("Có tiền", AccountType.SAVINGS, 10_000L));

        assertThat(errorCode(() -> accountService.close(withMoney.getId(), withMoney.getVersion())))
                .isEqualTo("ACCOUNT_BALANCE_NOT_ZERO");

        UUID f = newFund(fam, fund.getId());
        assertThat(errorCode(() -> accountService.close(fund.getId(), fund.getVersion())))
                .isEqualTo("ACCOUNT_HAS_OPEN_FUNDS");
        jdbc.update("UPDATE funds SET closed_at = now() WHERE id = ?", f);

        recurringItem(fam, "Tiền điện", "EXPENSE", cash.getId(), null, 500_000L, 5, MONTH);
        assertThat(errorCode(() -> accountService.close(cash.getId(), cash.getVersion())))
                .isEqualTo("ACCOUNT_IN_USE");

        AccountResponse closed = accountService.close(fund.getId(), fund.getVersion());
        assertThat(closed.isClosed()).isTrue();
        assertThat(accountService.listAll(false)).extracting(AccountResponse::getId).doesNotContain(fund.getId());
        assertThat(accountService.listAll(true)).extracting(AccountResponse::getId).contains(fund.getId());

        // Ghi giao dịch vào tài khoản đã đóng: trigger chặn.
        assertThat(errorCode(() -> transactionService.save(TxFactory.income(fund.getId(), 1_000L, MONTH))))
                .isEqualTo("ACCOUNT_CLOSED");

        // Phiên bản cũ -> xung đột.
        assertThat(errorCode(() -> accountService.reopen(fund.getId(), fund.getVersion())))
                .isEqualTo("ACCOUNT_VERSION_CONFLICT");
        AccountResponse reopened = accountService.reopen(fund.getId(), closed.getVersion());
        assertThat(reopened.isClosed()).isFalse();

        // Xóa: chỉ tài khoản chưa có gì.
        assertThat(errorCode(() -> accountService.delete(withMoney.getId(), withMoney.getVersion())))
                .isEqualTo("ACCOUNT_HAS_HISTORY");
        AccountResponse empty = accountService.create(create("Trống", AccountType.BANK, null));
        accountService.delete(empty.getId(), empty.getVersion());
        assertThat(accountService.listAll(true)).extracting(AccountResponse::getId).doesNotContain(empty.getId());
    }

    @Test
    void update_renameAndTypeLock() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        AccountResponse a = accountService.create(create("A", AccountType.CASH, 1_000L));
        accountService.create(create("B", AccountType.CASH, null));

        AccountUpdateRequest dup = new AccountUpdateRequest();
        dup.setName("b");
        dup.setVersion(a.getVersion());
        assertThat(errorCode(() -> accountService.update(a.getId(), dup))).isEqualTo("ACCOUNT_NAME_DUPLICATE");

        AccountUpdateRequest type = new AccountUpdateRequest();
        type.setName("A");
        type.setType(AccountType.SAVINGS);
        type.setVersion(a.getVersion());
        assertThat(errorCode(() -> accountService.update(a.getId(), type))).isEqualTo("ACCOUNT_TYPE_LOCKED");

        AccountUpdateRequest ok = new AccountUpdateRequest();
        ok.setName("A mới");
        ok.setNote("ghi chú");
        ok.setVersion(a.getVersion());
        AccountResponse updated = accountService.update(a.getId(), ok);
        assertThat(updated.getName()).isEqualTo("A mới");
        assertThat(updated.getVersion()).isEqualTo(a.getVersion() + 1);
        assertThat(errorCode(() -> accountService.update(a.getId(), ok))).isEqualTo("ACCOUNT_VERSION_CONFLICT");
    }

    @Test
    void overview_groupsAndTotals() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        accountService.create(create("Chi tiêu", AccountType.CASH, 15_000_000L));
        accountService.create(create("Sổ", AccountType.SAVINGS, 100_000_000L));
        accountService.create(create("Ứng", AccountType.ADVANCE, -8_000_000L));
        newLiability(fam, 30_000_000L);

        var o = accountService.overview(null, false);
        assertThat(o.getTotalAssets()).isEqualTo(115_000_000L);
        assertThat(o.getTotalAdvance()).isEqualTo(-8_000_000L);
        assertThat(o.getTotalDebt()).isEqualTo(30_000_000L);
        assertThat(o.getNetWorth()).isEqualTo(115_000_000L - 8_000_000L - 30_000_000L);
        assertThat(o.getGroups()).extracting(g -> g.getType()).containsExactly("CASH", "SAVINGS", "ADVANCE");
        long sum = o.getGroups().stream().mapToLong(g -> g.getTotal()).sum();
        assertThat(sum).isEqualTo(15_000_000L + 100_000_000L - 8_000_000L);
    }
}
