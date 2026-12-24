package com.familyfinance.service.analytics;

import com.familyfinance.dto.DebtOverviewDTO;
import com.familyfinance.dto.DebtOverviewItemDTO;
import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.LoanDetailDTO;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.service.LoanService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chỉ số tương lai (SCHEDULE): đáo hạn sổ tiết kiệm, lãi dự kiến, lịch trả gốc / lãi khoản vay.
 * Sổ / lịch lấy từ cùng service của trang Tài khoản và Khoản vay (SnapshotSource, LoanService).
 */
@Component
@RequiredArgsConstructor
public class ScheduleSource implements MetricSource {

    private static final Set<String> SUPPORTED = Set.of("maturity_schedule", "expected_interest", "repayment_schedule");

    private final SnapshotSource snapshots;
    private final LoanService loanService;

    /** Nguồn này có phụ trách chỉ số không. */
    @Override
    public boolean supports(String metric) {
        return SUPPORTED.contains(metric);
    }

    /** Lấy chuỗi số liệu của chỉ số. */
    @Override
    public List<SeriesDTO> fetch(QueryContext ctx, MetricRegistry.Metric metric) {
        return "repayment_schedule".equals(metric.key()) ? repayment(ctx, metric) : maturity(ctx, metric);
    }

    /** Sổ tiết kiệm theo tháng đáo hạn; sổ đã đáo hạn xếp vào tháng hiện tại (cờ matured trong items). */
    private List<SeriesDTO> maturity(QueryContext ctx, MetricRegistry.Metric metric) {
        boolean interest = "expected_interest".equals(metric.key());
        boolean byAccount = "account".equals(ctx.groupBy());
        Set<String> accIds = ids(ctx.filters().getAccountIds());
        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), false);
        Map<String, String> labels = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        List<Map<String, Object>> incomplete = new ArrayList<>();
        YearMonth now = ctx.thisMonth();

        var overview = snapshots.accounts(ctx);
        for (var grp : overview.getGroups()) {
            for (var a : grp.getAccounts()) {
                if (!"SAVINGS".equals(a.getType())) continue;
                if (!accIds.isEmpty() && !accIds.contains(a.getId().toString())) continue;
                var s = a.getSavings();
                long balance = a.getBalance() == null ? 0 : a.getBalance();
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", a.getId());
                item.put("name", a.getName());
                item.put("balance", balance);
                item.put("bank", s != null ? s.getBank() : null);
                item.put("maturityDate", s != null ? s.getMaturityDate() : null);
                item.put("expectedInterest", s != null ? s.getExpectedInterest() : null);
                item.put("maturityStatus", s != null && s.getMaturityStatus() != null ? s.getMaturityStatus() : "NONE");
                item.put("daysToMaturity", s != null ? s.getDaysToMaturity() : null);
                if (s == null || s.getMaturityDate() == null) {
                    incomplete.add(item);
                    continue;
                }
                YearMonth due = YearMonth.from(s.getMaturityDate());
                boolean matured = "MATURED".equals(s.getMaturityStatus()) || due.isBefore(now);
                item.put("matured", matured);
                String month = (matured ? now : due).toString();
                item.put("month", month);
                items.add(item);
                long value = interest ? (s.getExpectedInterest() == null ? 0 : s.getExpectedInterest()) : balance;
                String group = byAccount ? a.getId().toString() : null;
                if (group != null) labels.put(group, a.getName());
                acc.add(group, PeriodMath.bucket(month, ctx.granularity()), value);
            }
        }
        List<SeriesDTO> out = byAccount
                ? acc.toSeries(metric.key(), metric.label(), g -> labels.getOrDefault(g, g))
                : new ArrayList<>(List.of(acc.single(metric.key(), metric.label())));
        if (!out.isEmpty()) {
            out.get(0).setItems(items);
        }
        if (!incomplete.isEmpty()) {
            List<Number> zeros = new ArrayList<>();
            ctx.periods().forEach(p -> zeros.add(0L));
            out.add(new SeriesDTO(metric.key(), SnapshotSource.INCOMPLETE, "Chưa đủ thông tin", zeros, incomplete));
        }
        return out;
    }

    /** Gốc / lãi còn phải trả theo tháng đến hạn trong [from, to]. groupBy time: hai chuỗi PRINCIPAL / INTEREST. */
    private List<SeriesDTO> repayment(QueryContext ctx, MetricRegistry.Metric metric) {
        boolean byLiability = "liability".equals(ctx.groupBy());
        Set<String> liab = ids(ctx.filters().getLiabilityIds());
        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), false);
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("PRINCIPAL", "Gốc");
        labels.put("INTEREST", "Lãi");
        LocalDate today = ctx.today();
        DebtOverviewDTO o = snapshots.debts(ctx);
        if (o.getItems() != null) {
            for (DebtOverviewItemDTO d : o.getItems()) {
                if (!liab.isEmpty() && !liab.contains(d.getLiabilityId().toString())) continue;
                String key = d.getLiabilityId().toString();
                labels.put(key, d.getName());
                if (d.isHasLoanTerms()) {
                    LoanDetailDTO detail = ctx.cached("sched.loan:" + key,
                            () -> loanService.schedule(d.getLiabilityId(), today));
                    for (InstallmentDTO i : detail.getInstallments()) {
                        if (i.getDueDate() == null) continue;
                        String month = YearMonth.from(i.getDueDate()).toString();
                        if (month.compareTo(ctx.range().fromKey()) < 0 || month.compareTo(ctx.range().toKey()) > 0) continue;
                        long principal = Math.max(0, i.getPrincipal() - i.getPaidPrincipal());
                        long interest = Math.max(0, i.getInterest() - i.getPaidInterest());
                        String period = PeriodMath.bucket(month, ctx.granularity());
                        if (byLiability) {
                            acc.add(key, period, principal + interest);
                        } else {
                            acc.add("PRINCIPAL", period, principal);
                            acc.add("INTEREST", period, interest);
                        }
                    }
                } else if (d.getDueDate() != null && d.getRemaining() > 0) {
                    String month = YearMonth.from(d.getDueDate()).toString();
                    if (month.compareTo(ctx.range().fromKey()) >= 0 && month.compareTo(ctx.range().toKey()) <= 0) {
                        String period = PeriodMath.bucket(month, ctx.granularity());
                        acc.add(byLiability ? key : "PRINCIPAL", period, d.getRemaining());
                    }
                }
            }
        }
        if (!byLiability) {
            acc.touch("PRINCIPAL");
            acc.touch("INTEREST");
        }
        return acc.toSeries(metric.key(), metric.label(), g -> labels.getOrDefault(g, g));
    }

    /** Danh sách mã sang tập chuỗi, null thành rỗng. */
    private static Set<String> ids(List<UUID> l) {
        Set<String> s = new HashSet<>();
        if (l != null) l.forEach(u -> s.add(u.toString()));
        return s;
    }
}
