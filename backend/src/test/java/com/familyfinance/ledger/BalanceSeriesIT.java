package com.familyfinance.ledger;

import com.familyfinance.dto.FundMovementRequest;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.service.FundService;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 008 T037 / T051: chuỗi số dư cuối tháng (research R5, data-model §3.2–3.5).
 * Tháng đã chốt lấy bản chốt; tháng mở lấy sổ cái; tháng sau p_until không có điểm; Σ quỹ + chưa phân bổ = số dư.
 */
class BalanceSeriesIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;

    @Autowired
    FundService fundService;

    @Autowired
    LiabilityService liabilityService;

    private Long balanceAt(UUID fam, UUID account, String month, String until) {
        List<Long> v = jdbc.queryForList(
                "SELECT balance FROM fn_account_balance_series(?, ?, ?, ?) WHERE account_id = ?",
                Long.class, fam, month, month, until, account);
        return v.isEmpty() ? null : v.get(0);
    }

    @Test
    void closedMonthUsesSnapshot_openMonthUsesLedger_futureHasNoPoint() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, "2026-09"));
        tx.save(TxFactory.expense(cash, 1_000_000, "2026-09"));
        closing.close(null, "2026-09");
        tx.save(TxFactory.income(cash, 2_000_000, "2026-10"));

        assertThat(balanceAt(fam, cash, "2026-08", "2026-11")).isZero();
        assertThat(balanceAt(fam, cash, "2026-09", "2026-11")).isEqualTo(4_000_000);
        assertThat(balanceAt(fam, cash, "2026-10", "2026-11")).isEqualTo(6_000_000);
        assertThat(balanceAt(fam, cash, "2026-11", "2026-11")).isEqualTo(ledgerBalance(cash));
        assertThat(balanceAt(fam, cash, "2026-12", "2026-11")).as("tháng tương lai").isNull();

        // Tháng đã chốt ưu tiên bản chốt: sửa thẳng bản chốt (chỉ trong test) thì chuỗi đọc theo bản chốt.
        jdbc.execute("SET session_replication_role = replica;\n"
                + "UPDATE monthly_closing_balances SET closing_balance = 4000001 WHERE account_id = '" + cash + "';\n"
                + "SET session_replication_role = origin;");
        assertThat(balanceAt(fam, cash, "2026-09", "2026-11")).isEqualTo(4_000_001);
        assertThat(balanceAt(fam, cash, "2026-10", "2026-11")).as("tháng mở vẫn theo sổ cái").isEqualTo(6_000_000);
    }

    @Test
    void fundsPlusUnallocatedEqualAccountBalance_everyMonth() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID acc = newAccount(fam, "FUND", "Quỹ chi tiêu chung");
        UUID a = newFund(fam, acc);
        UUID b = UUID.randomUUID();
        jdbc.update("INSERT INTO funds (id, family_id, account_id, name, type, locked) VALUES (?, ?, ?, 'Quỹ B', 'YEARLY', false)",
                b, fam, acc);
        tx.save(TxFactory.income(acc, 10_000_000, "2026-09"));
        fundService.move(move(acc, a, 3_000_000L));
        TransactionRequest spend = TxFactory.expense(null, 500_000, "2026-10");
        spend.setFundId(a);
        tx.save(spend);
        fundService.move(move(acc, b, 1_000_000L));

        for (String m : List.of("2026-09", "2026-10", "2026-11")) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT fund_id, balance FROM fn_fund_balance_series(?, ?, ?, '2026-11') WHERE account_id = ?",
                    fam, m, m, acc);
            long sum = rows.stream().mapToLong(r -> ((Number) r.get("balance")).longValue()).sum();
            assertThat(sum).as("Σ quỹ + chưa phân bổ tháng " + m).isEqualTo(balanceAt(fam, acc, m, "2026-11"));
        }
        Long current = jdbc.queryForObject(
                "SELECT balance FROM fn_fund_balance_series(?, '2026-11', '2026-11', '2026-11') WHERE fund_id = ?",
                Long.class, fam, a);
        assertThat(current).isEqualTo(jdbc.queryForObject("SELECT fn_fund_balance(?)", Long.class, a));
    }

    @Test
    void liabilitySeriesMatchesProgress_andFamiliesAreIsolated() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, "2026-09"));
        UUID debt = newLiability(fam, 3_000_000);
        liabilityService.pay(debt, payRequest(fam, cash, 1_000_000, "2026-10"));

        List<Map<String, Object>> series = jdbc.queryForList(
                "SELECT month, remaining FROM fn_liability_balance_series(?, '2026-09', '2026-12', '2026-11') "
                        + "WHERE liability_id = ? ORDER BY month", fam, debt);
        List<Map<String, Object>> progress = jdbc.queryForList(
                "SELECT month, remaining FROM fn_liability_progress(?, '2026-09', '2026-11') ORDER BY month", debt);
        assertThat(series).isEqualTo(progress);

        UUID other = newFamily();
        assertThat(jdbc.queryForList("SELECT * FROM fn_account_balance_series(?, '2026-09', '2026-11', '2026-11')", other))
                .isEmpty();
        assertThat(jdbc.queryForList("SELECT * FROM fn_liability_balance_series(?, '2026-09', '2026-11', '2026-11')", other))
                .isEmpty();
    }

    private static FundMovementRequest move(UUID account, UUID toFund, long amount) {
        FundMovementRequest r = new FundMovementRequest();
        r.setAccountId(account);
        // Ngày cố định trong tháng mốc 2026-11, để kết quả không đổi theo ngày chạy test
        r.setDate(LocalDate.of(2026, 11, 15));
        FundMovementRequest.Line l = new FundMovementRequest.Line();
        l.setToFundId(toFund);
        l.setAmount(amount);
        r.setLines(List.of(l));
        return r;
    }
}
