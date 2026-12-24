package com.familyfinance.service.analytics;

import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.repository.AnalyticsRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chỉ số dòng tiền (FLOW) từ fn_month_flow_items / fn_month_flow — một công thức duy nhất cho tiền vào,
 * tiền ra, tích lũy, rút, còn lại (research R4, data-model §3.1). Java chỉ cộng các dòng đã được SQL phân loại.
 */
@Component
@RequiredArgsConstructor
public class FlowSource implements MetricSource {

    private static final Set<String> SUPPORTED = Set.of(
            "income", "expense", "expense_fixed", "expense_manual", "debt_payment", "advance_repay",
            "allocation", "withdrawal", "net_allocation", "remaining", "remaining_after_credit",
            "allocation_rate", "keep_rate", "loan_interest");

    private static final Set<String> EXPENSE_BUCKETS = Set.of("EXP_FIXED", "EXP_MANUAL", "DEBT", "ADVANCE");
    private static final Set<String> ALLOC_BUCKETS = Set.of("ALLOC_FUND", "ALLOC_SAVINGS");

    private final AnalyticsRepo repo;
    private final Names names;

    /** Một dòng đã phân loại của fn_month_flow_items. */
    record Item(String month, LocalDate date, String bucket, long amount, String owner, UUID fundId,
                UUID recurringItemId, UUID accountFrom, UUID accountTo) {
    }

    /** Nguồn này có phụ trách chỉ số không. */
    @Override
    public boolean supports(String metric) {
        return SUPPORTED.contains(metric);
    }

    /** Lấy chuỗi số liệu của chỉ số. */
    @Override
    public List<SeriesDTO> fetch(QueryContext ctx, MetricRegistry.Metric metric) {
        String key = metric.key();
        switch (key) {
            case "loan_interest":
                return List.of(fromMonthFlow(ctx, key, metric.label(), 15));
            case "remaining_after_credit": {
                SeriesDTO remaining = itemsSeries(ctx, metric, "remaining").get(0);
                SeriesDTO credit = fromMonthFlow(ctx, "credit", "", 13);
                List<Number> v = new ArrayList<>();
                for (int i = 0; i < remaining.getValues().size(); i++) {
                    v.add(remaining.getValues().get(i).longValue() - credit.getValues().get(i).longValue());
                }
                return List.of(new SeriesDTO(key, null, metric.label(), v));
            }
            case "allocation_rate":
            case "keep_rate": {
                SeriesDTO inc = itemsSeries(ctx, metric, "income").get(0);
                SeriesDTO alloc = itemsSeries(ctx, metric, "allocation").get(0);
                SeriesDTO rem = itemsSeries(ctx, metric, "remaining").get(0);
                List<Number> v = new ArrayList<>();
                for (int i = 0; i < inc.getValues().size(); i++) {
                    long in = inc.getValues().get(i).longValue();
                    long top = alloc.getValues().get(i).longValue()
                            + ("keep_rate".equals(key) ? rem.getValues().get(i).longValue() : 0);
                    v.add(in == 0 ? null : BigDecimal.valueOf(top * 100.0 / in).setScale(1, RoundingMode.HALF_UP));
                }
                return List.of(new SeriesDTO(key, null, metric.label(), v));
            }
            default:
                return itemsSeries(ctx, metric, key);
        }
    }

    /** Cộng các dòng đã phân loại theo kỳ và (nếu có) theo nhóm. */
    private List<SeriesDTO> itemsSeries(QueryContext ctx, MetricRegistry.Metric filterOwner, String base) {
        AnalyticsFilters f = ctx.filters();
        String groupBy = ctx.groupBy();
        Set<String> owners = filterOwner.supportsFilter("owner") ? set(f.getOwner()) : Set.of();
        Set<String> funds = filterOwner.supportsFilter("fund") ? uuidSet(f.getFundIds()) : Set.of();
        Set<String> groups = filterOwner.supportsFilter("expense_group") ? set(f.getExpenseGroups()) : Set.of();
        Set<String> accounts = filterOwner.supportsFilter("account") ? uuidSet(f.getAccountIds()) : Set.of();

        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), false);
        for (Item it : items(ctx)) {
            long w = weight(base, it.bucket());
            if (w == 0) {
                continue;
            }
            if (!owners.isEmpty() && !owners.contains(it.owner())) continue;
            if (!funds.isEmpty() && (it.fundId() == null || !funds.contains(it.fundId().toString()))) continue;
            if (!groups.isEmpty() && !groups.contains(expenseGroup(it.bucket()))) continue;
            if (!accounts.isEmpty()) {
                UUID a = accountOf(it);
                if (a == null || !accounts.contains(a.toString())) continue;
            }
            String group = "time".equals(groupBy) ? null : groupKey(groupBy, it);
            acc.add(group, ctx.periodOf(it.month(), it.date()), w * it.amount());
        }
        if ("time".equals(groupBy)) {
            return List.of(acc.single(base, null));
        }
        return acc.toSeries(base, null, g -> names.label(ctx, groupBy, g));
    }

    /** Dấu của một nhóm dòng tiền trong một chỉ số gốc (0 = không thuộc). */
    static long weight(String base, String bucket) {
        switch (base) {
            case "income":
                return "INCOME".equals(bucket) ? 1 : 0;
            case "expense":
                return EXPENSE_BUCKETS.contains(bucket) ? 1 : 0;
            case "expense_fixed":
                return "EXP_FIXED".equals(bucket) ? 1 : 0;
            case "expense_manual":
                return "EXP_MANUAL".equals(bucket) ? 1 : 0;
            case "debt_payment":
                return "DEBT".equals(bucket) ? 1 : 0;
            case "advance_repay":
                return "ADVANCE".equals(bucket) ? 1 : 0;
            case "allocation":
                return ALLOC_BUCKETS.contains(bucket) ? 1 : 0;
            case "withdrawal":
                return "WITHDRAWAL".equals(bucket) ? 1 : 0;
            case "net_allocation":
                return ALLOC_BUCKETS.contains(bucket) ? 1 : "WITHDRAWAL".equals(bucket) ? -1 : 0;
            case "remaining":
                if ("INCOME".equals(bucket)) return 1;
                if (EXPENSE_BUCKETS.contains(bucket) || ALLOC_BUCKETS.contains(bucket)) return -1;
                return 0;
            default:
                return 0;
        }
    }

    /** Nhóm tiền ra tương ứng với phân loại của giao dịch. */
    static String expenseGroup(String bucket) {
        return switch (bucket) {
            case "EXP_FIXED" -> "FIXED";
            case "EXP_MANUAL" -> "MANUAL";
            case "DEBT" -> "DEBT";
            case "ADVANCE" -> "ADVANCE";
            default -> Names.NONE;
        };
    }

    /** Tài khoản "của" một dòng: thu → tài khoản nhận; rút → tài khoản nguồn; còn lại → tài khoản đích. */
    private static UUID accountOf(Item it) {
        if ("WITHDRAWAL".equals(it.bucket())) {
            return it.accountFrom();
        }
        if ("INCOME".equals(it.bucket()) || ALLOC_BUCKETS.contains(it.bucket())) {
            return it.accountTo();
        }
        return it.accountFrom();
    }

    /** Khóa nhóm của một giao dịch theo cách nhóm đã chọn. */
    private static String groupKey(String groupBy, Item it) {
        return switch (groupBy) {
            case "owner" -> it.owner();
            case "expense_group" -> expenseGroup(it.bucket());
            case "fund" -> it.fundId() == null ? Names.NONE : it.fundId().toString();
            case "recurring_item" -> it.recurringItemId() == null ? Names.NONE : it.recurringItemId().toString();
            case "account" -> {
                UUID a = accountOf(it);
                yield a == null ? Names.NONE : a.toString();
            }
            default -> null;
        };
    }

    /** Một cột của fn_month_flow theo kỳ (mua trả sau, lãi vay — không lọc theo người chi). */
    private SeriesDTO fromMonthFlow(QueryContext ctx, String metric, String label, int column) {
        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), false);
        for (Object[] r : monthFlowRows(ctx)) {
            String month = (String) r[0];
            acc.add(null, PeriodMath.bucket(month, ctx.granularity()), num(r[column]));
        }
        return acc.single(metric, label);
    }

    /** Các dòng tiền trong khoảng, có lưu tạm. */
    private List<Item> items(QueryContext ctx) {
        String key = "flow.items:" + ctx.range().fromKey() + ":" + ctx.range().toKey();
        return ctx.cached(key, () -> {
            List<Item> out = new ArrayList<>();
            for (Object[] r : repo.flowItems(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey())) {
                out.add(new Item((String) r[0], toDate(r[1]), (String) r[2], num(r[3]), (String) r[4],
                        (UUID) r[5], (UUID) r[6], (UUID) r[7], (UUID) r[8]));
            }
            return out;
        });
    }

    /** Số tổng hợp dòng tiền theo tháng, có lưu tạm. */
    private List<Object[]> monthFlowRows(QueryContext ctx) {
        String key = "flow.month:" + ctx.range().fromKey() + ":" + ctx.range().toKey();
        return ctx.cached(key, () -> repo.monthFlow(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey()));
    }

    /** Đọc số từ kết quả truy vấn, null tính là 0. */
    static long num(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }

    /** Đổi giá trị ngày từ truy vấn native sang LocalDate. */
    static LocalDate toDate(Object o) {
        if (o == null) return null;
        if (o instanceof LocalDate d) return d;
        if (o instanceof java.sql.Date d) return d.toLocalDate();
        return LocalDate.parse(o.toString().substring(0, 10));
    }

    /** Danh sách sang tập hợp, null thành rỗng. */
    private static Set<String> set(List<String> l) {
        return l == null ? Set.of() : new HashSet<>(l);
    }

    /** Danh sách mã sang tập chuỗi, null thành rỗng. */
    private static Set<String> uuidSet(List<UUID> l) {
        Set<String> s = new HashSet<>();
        if (l != null) {
            l.forEach(u -> s.add(u.toString()));
        }
        return s;
    }

    /** Dùng cho MonthDetailService: một dòng fn_month_flow của một tháng. */
    public Map<String, Long> monthTotals(UUID familyId, String month) {
        List<Object[]> rows = repo.monthFlow(familyId, month, month);
        Map<String, Long> m = new HashMap<>();
        if (rows.isEmpty()) {
            return m;
        }
        Object[] r = rows.get(0);
        String[] cols = {"month", "income", "expenseFixed", "expenseManual", "debtPayment", "advanceRepay", "expense",
                "allocationFund", "allocationSavings", "allocation", "withdrawal", "netAllocation", "remaining",
                "creditPurchases", "remainingAfterCredit", "loanInterest"};
        for (int i = 1; i < cols.length; i++) {
            m.put(cols[i], num(r[i]));
        }
        return m;
    }
}
