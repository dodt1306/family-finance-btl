package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.FundType;
import com.familyfinance.dto.FundMovementRequest;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.FundUpsertRequest;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.FundService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 US4 (T061): phân bổ ban đầu, chuyển giữa quỹ, hủy lô, bất biến số dư. */
class FundMovementIT extends AbstractLedgerIT {

    @Autowired
    FundService fundService;

    @Autowired
    TransactionService transactionService;

    static final String MONTH = YearMonth.now().toString();

    UUID fund(UUID account, String name) {
        FundUpsertRequest r = new FundUpsertRequest();
        r.setName(name);
        r.setType(FundType.GENERAL);
        r.setAccountId(account);
        return fundService.create(r).getId();
    }

    static FundMovementRequest move(UUID account, String requestId, Object... lines) {
        FundMovementRequest r = new FundMovementRequest();
        r.setAccountId(account);
        r.setRequestId(requestId);
        List<FundMovementRequest.Line> ls = new ArrayList<>();
        for (int i = 0; i < lines.length; i += 3) {
            FundMovementRequest.Line l = new FundMovementRequest.Line();
            l.setFromFundId((UUID) lines[i]);
            l.setToFundId((UUID) lines[i + 1]);
            l.setAmount((Long) lines[i + 2]);
            ls.add(l);
        }
        r.setLines(ls);
        return r;
    }

    long fundBalance(UUID f) {
        return jdbc.queryForObject("SELECT fn_fund_balance(?)", Long.class, f);
    }

    long unallocated(UUID account) {
        return jdbc.queryForObject("SELECT fn_fund_unallocated(?)", Long.class, account);
    }

    void assertInvariant(UUID account) {
        long sum = jdbc.queryForObject("SELECT coalesce(sum(fn_fund_balance(id)),0) FROM funds WHERE account_id = ?",
                Long.class, account);
        assertThat(sum + unallocated(account)).isEqualTo(ledgerBalance(account));
    }

    @Test
    void initialAllocation_transfer_reverse() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID acc = newAccount(fam, "FUND", "Quỹ chi tiêu chung");
        transactionService.save(TxFactory.income(acc, 10_000_000L, MONTH));
        long expense = monthExpense(fam, MONTH);
        UUID a = fund(acc, "Chi phí cố định");
        UUID b = fund(acc, "Tiền hiếu hỉ");
        UUID c = fund(acc, "Chi phí học");

        var res = fundService.move(move(acc, "init-1", null, a, 5_000_000L, null, b, 1_000_000L, null, c, 3_000_000L));
        assertThat(fundBalance(a)).isEqualTo(5_000_000L);
        assertThat(fundBalance(b)).isEqualTo(1_000_000L);
        assertThat(unallocated(acc)).isEqualTo(1_000_000L);
        assertThat(ledgerBalance(acc)).isEqualTo(10_000_000L);
        assertThat(res.getAccount().getUnallocated()).isEqualTo(1_000_000L);
        assertInvariant(acc);

        // Gửi lại cùng requestId: không ghi trùng.
        var replay = fundService.move(move(acc, "init-1", null, a, 5_000_000L, null, b, 1_000_000L, null, c, 3_000_000L));
        assertThat(replay.getBatchId()).isEqualTo(res.getBatchId());
        assertThat(fundBalance(a)).isEqualTo(5_000_000L);

        // Chuyển A -> B.
        var t = fundService.move(move(acc, null, a, b, 2_000_000L));
        assertThat(fundBalance(a)).isEqualTo(3_000_000L);
        assertThat(fundBalance(b)).isEqualTo(3_000_000L);
        assertInvariant(acc);

        // Thiếu tiền: không ghi dòng nào.
        assertThat(errorCode(() -> fundService.move(move(acc, null, a, b, 4_000_000L)))).isEqualTo("FUND_INSUFFICIENT");
        assertThat(errorCode(() -> fundService.move(move(acc, null, null, c, 2_000_000L)))).isEqualTo("FUND_INSUFFICIENT");
        assertThat(fundBalance(a)).isEqualTo(3_000_000L);

        // Sai tài khoản / trùng quỹ.
        UUID other = newAccount(fam, "FUND", "Quỹ khác");
        UUID x = fund(other, "X");
        assertThat(errorCode(() -> fundService.move(move(acc, null, a, x, 1_000L)))).isEqualTo("FUND_ACCOUNT_MISMATCH");
        assertThat(errorCode(() -> fundService.move(move(acc, null, a, a, 1_000L)))).isEqualTo("SAME_FUND");

        // Hủy lô chuyển: về như trước; hủy lần 2 bị từ chối.
        fundService.reverseBatch(t.getBatchId());
        assertThat(fundBalance(a)).isEqualTo(5_000_000L);
        assertThat(fundBalance(b)).isEqualTo(1_000_000L);
        assertThat(errorCode(() -> fundService.reverseBatch(t.getBatchId()))).isEqualTo("FUND_BATCH_REVERSED");
        assertInvariant(acc);

        // Phân bổ không đổi thu / chi.
        assertThat(monthExpense(fam, MONTH)).isEqualTo(expense);

        // Lịch sử quỹ A: số dư sau dòng mới nhất = số dư quỹ.
        var h = fundService.history(a, null, 0, 50);
        assertThat(h.getItems().get(0).getBalanceAfter()).isEqualTo(fundBalance(a));
    }

    @Test
    void closedMonth_rejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID acc = newAccount(fam, "FUND", "Quỹ");
        transactionService.save(TxFactory.income(acc, 1_000_000L, MONTH));
        UUID a = fund(acc, "A");
        FundMovementRequest r = move(acc, null, null, a, 1_000L);
        r.setDate(java.time.LocalDate.of(2026, 1, 10));
        markClosed(fam, "2026-01");
        assertThat(errorCode(() -> fundService.move(r))).isEqualTo("PERIOD_CLOSED");
    }

    @Test
    void expenseOverFundBalance_isSavedWithWarning() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID acc = newAccount(fam, "FUND", "Quỹ");
        transactionService.save(TxFactory.income(acc, 5_000_000L, MONTH));
        UUID a = fund(acc, "Tiền hiếu hỉ");
        fundService.move(move(acc, null, null, a, 500_000L));

        TransactionRequest exp = TxFactory.expense(null, 1_000_000L, MONTH);
        exp.setFundId(a);
        TransactionResponse saved = transactionService.save(exp);
        assertThat(saved.getWarnings()).singleElement().satisfies(w -> {
            assertThat(w.getCode()).isEqualTo("FUND_NEGATIVE");
            assertThat(w.getBalance()).isEqualTo(-500_000L);
        });
        FundOverviewDTO o = fundService.overview(false);
        assertThat(o.getAccounts().get(0).getFunds().get(0).getBalance()).isEqualTo(-500_000L);
        assertInvariant(acc);
    }
}
