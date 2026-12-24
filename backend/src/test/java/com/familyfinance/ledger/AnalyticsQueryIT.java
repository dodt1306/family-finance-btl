package com.familyfinance.ledger;

import com.familyfinance.dto.AccountOverviewDTO;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.analytics.AnalyticsBatchRequest;
import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.AnalyticsQuery;
import com.familyfinance.dto.analytics.AnalyticsResult;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.FundService;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import com.familyfinance.service.analytics.AnalyticsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 008 T025 / T038 / T047 / T052 / T068: POST /api/analytics/query qua AnalyticsService — khớp hàm SQL và các trang
 * Tài khoản / Quỹ / Khoản vay (SC-002), giới hạn khoảng, so sánh kỳ, bộ lọc, lỗi theo từng truy vấn, cô lập gia đình.
 */
class AnalyticsQueryIT extends AbstractLedgerIT {

    @Autowired
    AnalyticsService analytics;

    @Autowired
    TransactionService tx;

    @Autowired
    AccountService accountService;

    @Autowired
    FundService fundService;

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    Clock clock;

    private YearMonth now() {
        return YearMonth.now(clock);
    }

    private static AnalyticsQuery q(String id, List<String> metrics, String groupBy, String from, String to) {
        AnalyticsQuery q = new AnalyticsQuery();
        q.setId(id);
        q.setMetrics(new ArrayList<>(metrics));
        q.setGroupBy(groupBy);
        q.setFrom(from);
        q.setTo(to);
        return q;
    }

    private List<AnalyticsResult> run(AnalyticsQuery... queries) {
        AnalyticsBatchRequest r = new AnalyticsBatchRequest();
        r.setQueries(new ArrayList<>(List.of(queries)));
        return analytics.runBatch(r).getResults();
    }

    private static List<Long> values(AnalyticsResult r, String metric) {
        return r.getSeries().stream().filter(s -> metric.equals(s.getMetric())).findFirst().orElseThrow()
                .getValues().stream().map(n -> n == null ? null : n.longValue()).toList();
    }

    private UUID familyWithFlows() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID savings = newAccount(fam, "SAVINGS", "Sổ");
        String m1 = now().minusMonths(2).toString();
        String m2 = now().minusMonths(1).toString();
        tx.save(TxFactory.income(cash, 20_000_000, m1));
        tx.save(TxFactory.expense(cash, 4_000_000, m1));
        tx.save(TxFactory.transfer(cash, savings, 3_000_000, m1));
        tx.save(TxFactory.income(cash, 21_000_000, m2));
        setOwner(tx.save(TxFactory.expense(cash, 6_000_000, m2)).getId(), "WIFE");
        tx.save(TxFactory.transfer(savings, cash, 1_000_000, m2));
        return fam;
    }

    @Test
    void timeSeriesMatchesFnMonthFlow_quarterAndDayAggregate() {
        UUID fam = familyWithFlows();
        String from = now().minusMonths(5).toString();
        String to = now().toString();
        List<AnalyticsResult> both = run(q("a", List.of("income", "expense", "allocation"), "time", from, to),
                q("b", List.of("remaining"), "time", from, to));
        AnalyticsResult r = both.get(0);
        r.getSeries().addAll(both.get(1).getSeries());

        assertThat(r.getStatus()).isEqualTo("OK");
        assertThat(r.getPeriods()).hasSize(6).first().isEqualTo(from);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM fn_month_flow(?, ?, ?)", fam, from, to);
        for (String metric : List.of("income", "expense", "allocation", "remaining")) {
            List<Long> expected = rows.stream().map(m -> ((Number) m.get(metric)).longValue()).toList();
            assertThat(values(r, metric)).as(metric).isEqualTo(expected);
        }

        AnalyticsQuery quarter = q("q", List.of("income"), "time", from, to);
        quarter.setGranularity("QUARTER");
        AnalyticsResult rq = run(quarter).get(0);
        long total = values(rq, "income").stream().mapToLong(Long::longValue).sum();
        assertThat(total).isEqualTo(41_000_000);

        AnalyticsQuery day = q("d", List.of("expense"), "time", null, null);
        day.setGranularity("DAY");
        day.setMonth(now().minusMonths(2).toString());
        AnalyticsResult rd = run(day).get(0);
        assertThat(rd.getPeriods()).hasSize(now().minusMonths(2).lengthOfMonth());
        assertThat(values(rd, "expense").stream().mapToLong(Long::longValue).sum()).isEqualTo(4_000_000);
    }

    @Test
    void rangeErrorsAreIsolatedPerQuery_andCombinationsAreChecked() {
        familyWithFlows();
        AnalyticsQuery tooLong = q("long", List.of("income"), "time",
                now().minusMonths(36).toString(), now().toString());
        AnalyticsQuery ok = q("ok", List.of("income"), "time", now().minusMonths(2).toString(), now().toString());
        AnalyticsQuery badCombo = q("combo", List.of("current_balance"), "owner", null, null);
        AnalyticsQuery mixed = q("mixed", List.of("current_balance", "income"), "time", null, null);

        List<AnalyticsResult> res = run(tooLong, ok, badCombo, mixed);
        assertThat(res.get(0).getStatus()).isEqualTo("ERROR");
        assertThat(res.get(0).getError().getCode()).isEqualTo("ANALYTICS_RANGE_INVALID");
        assertThat(res.get(1).getStatus()).isEqualTo("OK");
        assertThat(res.get(2).getError().getCode()).isEqualTo("ANALYTICS_INVALID_COMBINATION");
        assertThat(res.get(3).getError().getCode()).isEqualTo("ANALYTICS_INVALID_COMBINATION");
    }

    @Test
    void compareReturnsAlignedShiftedSeries() {
        familyWithFlows();
        String from = now().minusMonths(1).toString();
        String to = now().toString();
        AnalyticsQuery prev = q("p", List.of("income"), "time", from, to);
        prev.setCompare("PREVIOUS");
        AnalyticsQuery shiftedAlone = q("s", List.of("income"), "time",
                now().minusMonths(3).toString(), now().minusMonths(2).toString());
        AnalyticsQuery yoyByOwner = q("o", List.of("expense"), "owner", from, to);
        yoyByOwner.setCompare("YOY");

        List<AnalyticsResult> res = run(prev, shiftedAlone, yoyByOwner);
        SeriesDTO cmp = res.get(0).getCompareSeries().get(0);
        assertThat(cmp.getValues()).hasSize(2);
        assertThat(cmp.getValues().stream().map(Number::longValue).toList()).isEqualTo(values(res.get(1), "income"));
        assertThat(res.get(2).getNotApplied()).contains("compare");
    }

    @Test
    void snapshotsMatchAccountFundAndLoanPages() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID fundAcc = newAccount(fam, "FUND", "Quỹ chi tiêu chung");
        UUID fund = newFund(fam, fundAcc);
        String m = now().toString();
        tx.save(TxFactory.income(cash, 9_000_000, m));
        tx.save(TxFactory.income(fundAcc, 2_000_000, m));
        UUID debt = newLiability(fam, 5_000_000);
        liabilityService.pay(debt, payRequest(fam, cash, 1_000_000, m));

        List<AnalyticsResult> res = run(
                q("acc", List.of("current_balance"), "account", null, null),
                q("fund", List.of("fund_current"), "fund", null, null),
                q("debt", List.of("debt_current"), "liability", null, null));

        AccountOverviewDTO ov = accountService.overview(now(), false);
        for (AccountOverviewDTO.Group g : ov.getGroups()) {
            for (AccountOverviewDTO.Item a : g.getAccounts()) {
                SeriesDTO s = res.get(0).getSeries().stream()
                        .filter(x -> a.getId().toString().equals(x.getGroup())).findFirst().orElseThrow();
                assertThat(s.getValues().get(0).longValue()).isEqualTo(a.getBalance());
            }
        }
        FundOverviewDTO fo = fundService.overview(false);
        long fundBal = fo.getAccounts().get(0).getFunds().get(0).getBalance();
        SeriesDTO fs = res.get(1).getSeries().stream().filter(x -> fund.toString().equals(x.getGroup()))
                .findFirst().orElseThrow();
        assertThat(fs.getValues().get(0).longValue()).isEqualTo(fundBal);
        assertThat(res.get(1).getSeries()).anyMatch(s -> s.getGroup().startsWith("UNALLOCATED:"));

        SeriesDTO ds = res.get(2).getSeries().stream().filter(x -> debt.toString().equals(x.getGroup()))
                .findFirst().orElseThrow();
        assertThat(ds.getValues().get(0).longValue()).isEqualTo(remaining(debt)).isEqualTo(4_000_000);
    }

    @Test
    void savingsDetail_dueSoonAndIncomplete() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID dueSoon = newAccount(fam, "SAVINGS", "Sổ sắp đáo hạn");
        UUID noInfo = newAccount(fam, "SAVINGS", "Sổ thiếu thông tin");
        String m = now().toString();
        tx.save(TxFactory.income(cash, 30_000_000, m));
        tx.save(TxFactory.transfer(cash, dueSoon, 10_000_000, m));
        tx.save(TxFactory.transfer(cash, noInfo, 5_000_000, m));
        LocalDate deposit = LocalDate.now(clock).minusMonths(6).plusDays(10);
        jdbc.update("INSERT INTO savings_details (account_id, family_id, bank, deposit_date, term_months, annual_rate) "
                + "VALUES (?, ?, 'VCB', ?, 6, 5.0)", dueSoon, fam, deposit);

        List<AnalyticsResult> res = run(
                q("bank", List.of("savings_detail"), "bank", null, null),
                q("cnt", List.of("savings_due_soon_count"), "none", null, null));
        assertThat(res.get(0).getStatus()).as(String.valueOf(res.get(0).getError())).isEqualTo("OK");
        assertThat(res.get(1).getStatus()).as(String.valueOf(res.get(1).getError())).isEqualTo("OK");
        List<SeriesDTO> banks = res.get(0).getSeries();
        assertThat(banks).anyMatch(s -> "VCB".equals(s.getGroup()) && s.getValues().get(0).longValue() == 10_000_000);
        assertThat(banks).anyMatch(s -> "INCOMPLETE".equals(s.getGroup()));
        long total = banks.stream().mapToLong(s -> s.getValues().get(0).longValue()).sum();
        AccountOverviewDTO ov = accountService.overview(now(), false);
        long savingsGroup = ov.getGroups().stream().filter(g -> "SAVINGS".equals(g.getType()))
                .mapToLong(AccountOverviewDTO.Group::getTotal).sum();
        assertThat(total).isEqualTo(savingsGroup);
        assertThat(res.get(1).getSeries().get(0).getValues().get(0).longValue()).isEqualTo(1);
    }

    @Test
    void filters_notAppliedAndMissingIds() {
        UUID fam = familyWithFlows();
        AnalyticsQuery q1 = q("bal", List.of("account_balance"), "time",
                now().minusMonths(2).toString(), now().toString());
        AnalyticsFilters f = new AnalyticsFilters();
        f.setOwner(List.of("WIFE"));
        q1.setFilters(f);

        AnalyticsQuery q2 = q("fund", List.of("expense"), "fund",
                now().minusMonths(2).toString(), now().toString());
        AnalyticsFilters f2 = new AnalyticsFilters();
        UUID foreign = UUID.randomUUID();
        f2.setFundIds(List.of(foreign));
        q2.setFilters(f2);

        AnalyticsQuery q3 = q("wife", List.of("expense"), "time",
                now().minusMonths(1).toString(), now().minusMonths(1).toString());
        AnalyticsFilters f3 = new AnalyticsFilters();
        f3.setOwner(List.of("WIFE"));
        q3.setFilters(f3);

        List<AnalyticsResult> res = run(q1, q2, q3);
        assertThat(res.get(0).getNotApplied()).contains("owner");
        assertThat(res.get(1).getMeta().getMissingFilterIds()).containsExactly(foreign);
        assertThat(res.get(1).getSeries()).isEmpty();
        assertThat(values(res.get(2), "expense")).containsExactly(6_000_000L);
        assertThat(fam).isNotNull();
    }

    @Test
    void multiMetricQueryMatchesEachMetricAlone_andNetWorthMatchesAccountsPage() {
        familyWithFlows();
        String from = now().minusMonths(2).toString();
        String to = now().toString();
        List<AnalyticsResult> res = run(
                q("all", List.of("expense", "net_allocation", "savings_total"), "time", from, to),
                q("e", List.of("expense"), "time", from, to),
                q("n", List.of("net_allocation"), "time", from, to),
                q("s", List.of("savings_total"), "time", from, to),
                q("nw", List.of("net_worth"), "time", to, to));
        assertThat(values(res.get(0), "expense")).isEqualTo(values(res.get(1), "expense"));
        assertThat(values(res.get(0), "net_allocation")).isEqualTo(values(res.get(2), "net_allocation"));
        assertThat(values(res.get(0), "savings_total")).isEqualTo(values(res.get(3), "savings_total"));
        assertThat(values(res.get(2), "net_allocation")).containsExactly(3_000_000L, -1_000_000L, 0L);

        AccountOverviewDTO ov = accountService.overview(now(), false);
        assertThat(values(res.get(4), "net_worth")).containsExactly(ov.getNetWorth());
    }

    @Test
    void otherFamilySeesNothing() {
        familyWithFlows();
        UUID other = newFamily();
        loginAs(newUser(other), other);
        AnalyticsResult r = run(q("x", List.of("income", "expense"), "time",
                now().minusMonths(2).toString(), now().toString())).get(0);
        assertThat(values(r, "income")).containsOnly(0L);
        assertThat(values(r, "expense")).containsOnly(0L);
    }
}
