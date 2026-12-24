package com.familyfinance.service.analytics;

import com.familyfinance.dto.AccountOverviewDTO;
import com.familyfinance.dto.DebtOverviewDTO;
import com.familyfinance.dto.DebtOverviewItemDTO;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.SavingsInfoDTO;
import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.FundService;
import com.familyfinance.service.LoanService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chỉ số "hiện tại" (SNAPSHOT): gọi lại đúng service của trang Tài khoản / Quỹ / Khoản vay (research R6) để số liệu
 * khớp 100% với các trang đó (SC-002). Không viết truy vấn tiền mới.
 */
@Component
@RequiredArgsConstructor
public class SnapshotSource implements MetricSource {

    private static final Set<String> SUPPORTED = Set.of(
            "current_balance", "savings_detail", "fund_current", "debt_current",
            "savings_due_soon_count", "fund_negative_count");

    public static final String INCOMPLETE = "INCOMPLETE";
    public static final String UNALLOCATED = "UNALLOCATED";

    private final AccountService accountService;
    private final FundService fundService;
    private final LoanService loanService;

    /** Nguồn này có phụ trách chỉ số không. */
    @Override
    public boolean supports(String metric) {
        return SUPPORTED.contains(metric);
    }

    /** Lấy chuỗi số liệu của chỉ số. */
    @Override
    public List<SeriesDTO> fetch(QueryContext ctx, MetricRegistry.Metric metric) {
        return switch (metric.key()) {
            case "current_balance" -> currentBalance(ctx, metric);
            case "savings_detail" -> savingsDetail(ctx, metric);
            case "savings_due_soon_count" -> List.of(count(metric, savingsItems(ctx).stream()
                    .filter(s -> "DUE_SOON".equals(s.get("maturityStatus")) || "MATURED".equals(s.get("maturityStatus")))
                    .count()));
            case "fund_current" -> fundCurrent(ctx, metric);
            case "fund_negative_count" -> List.of(count(metric, fundItems(ctx).stream()
                    .filter(i -> Boolean.TRUE.equals(i.get("negative")) && i.get("id") != null).count()));
            case "debt_current" -> debtCurrent(ctx, metric);
            default -> List.of();
        };
    }

    /* ========================= Tài khoản ========================= */

    /** Tổng quan tài khoản, lấy một lần cho cả lô. */
    AccountOverviewDTO accounts(QueryContext ctx) {
        boolean includeClosed = ctx.filters().includeClosedOrFalse();
        return ctx.cached("snap.accounts:" + includeClosed,
                () -> accountService.overview(YearMonth.from(ctx.today()), includeClosed));
    }

    /** Số dư hiện tại của các tài khoản. */
    private List<SeriesDTO> currentBalance(QueryContext ctx, MetricRegistry.Metric metric) {
        AnalyticsFilters f = ctx.filters();
        Set<String> accIds = ids(f.getAccountIds());
        Set<String> types = new HashSet<>(nz(f.getAccountTypes()));
        Grouper g = new Grouper();
        for (AccountOverviewDTO.Group grp : accounts(ctx).getGroups()) {
            for (AccountOverviewDTO.Item a : grp.getAccounts()) {
                if (!accIds.isEmpty() && !accIds.contains(a.getId().toString())) continue;
                if (!types.isEmpty() && !types.contains(a.getType())) continue;
                long bal = a.getBalance() == null ? 0 : a.getBalance();
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", a.getId());
                item.put("name", a.getName());
                item.put("type", a.getType());
                item.put("balance", bal);
                item.put("closed", a.isClosed());
                item.put("negative", bal < 0);
                String key = switch (ctx.groupBy()) {
                    case "account" -> a.getId().toString();
                    case "account_type" -> a.getType();
                    default -> null;
                };
                String label = switch (ctx.groupBy()) {
                    case "account" -> a.getName();
                    case "account_type" -> Names.ACCOUNT_TYPE.getOrDefault(a.getType(), a.getType());
                    default -> metric.label();
                };
                g.add(key, label, bal, item);
            }
        }
        return g.toSeries(metric.key());
    }

    /* ========================= Sổ tiết kiệm ========================= */

    /** Các sổ tiết kiệm kèm lãi và ngày đáo hạn. */
    private List<Map<String, Object>> savingsItems(QueryContext ctx) {
        Set<String> accIds = ids(ctx.filters().getAccountIds());
        return ctx.cached("snap.savings:" + ctx.filters().includeClosedOrFalse() + ":" + accIds, () -> {
            List<Map<String, Object>> out = new ArrayList<>();
            for (AccountOverviewDTO.Group grp : accounts(ctx).getGroups()) {
                for (AccountOverviewDTO.Item a : grp.getAccounts()) {
                    if (!"SAVINGS".equals(a.getType())) continue;
                    if (!accIds.isEmpty() && !accIds.contains(a.getId().toString())) continue;
                    SavingsInfoDTO s = a.getSavings();
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", a.getId());
                    item.put("name", a.getName());
                    item.put("balance", a.getBalance() == null ? 0L : a.getBalance());
                    item.put("bank", s != null ? s.getBank() : null);
                    item.put("termMonths", s != null ? s.getTermMonths() : null);
                    item.put("annualRate", s != null ? s.getAnnualRate() : null);
                    item.put("depositDate", s != null ? s.getDepositDate() : null);
                    item.put("maturityDate", s != null ? s.getMaturityDate() : null);
                    item.put("expectedInterest", s != null ? s.getExpectedInterest() : null);
                    item.put("maturityStatus", s != null && s.getMaturityStatus() != null ? s.getMaturityStatus() : "NONE");
                    item.put("daysToMaturity", s != null ? s.getDaysToMaturity() : null);
                    item.put("closed", a.isClosed());
                    out.add(item);
                }
            }
            return out;
        });
    }

    /** Tiền tiết kiệm nhóm theo sổ, ngân hàng, lãi suất... */
    private List<SeriesDTO> savingsDetail(QueryContext ctx, MetricRegistry.Metric metric) {
        Grouper g = new Grouper();
        for (Map<String, Object> s : savingsItems(ctx)) {
            long bal = ((Number) s.get("balance")).longValue();
            String key;
            String label;
            switch (ctx.groupBy()) {
                case "account" -> {
                    key = s.get("id").toString();
                    label = (String) s.get("name");
                }
                case "bank" -> {
                    String bank = (String) s.get("bank");
                    key = bank == null || bank.isBlank() ? INCOMPLETE : bank.trim();
                    label = INCOMPLETE.equals(key) ? "Chưa đủ thông tin" : key;
                }
                case "term" -> {
                    Integer term = (Integer) s.get("termMonths");
                    key = term == null ? INCOMPLETE : String.valueOf(term);
                    label = term == null ? "Chưa đủ thông tin" : term + " tháng";
                }
                case "rate_band" -> {
                    key = rateBand((BigDecimal) s.get("annualRate"));
                    label = INCOMPLETE.equals(key) ? "Chưa đủ thông tin" : key;
                }
                default -> {
                    key = null;
                    label = metric.label();
                }
            }
            g.add(key, label, bal, s);
        }
        return g.toSeries(metric.key());
    }

    /** Khoảng lãi suất để nhóm. */
    static String rateBand(BigDecimal rate) {
        if (rate == null) return INCOMPLETE;
        double r = rate.doubleValue();
        if (r < 4) return "<4%";
        if (r < 5) return "4–5%";
        if (r < 6) return "5–6%";
        return "≥6%";
    }

    /* ========================= Quỹ ========================= */

    /** Các quỹ và phần chưa phân bổ. */
    private List<Map<String, Object>> fundItems(QueryContext ctx) {
        boolean includeClosed = ctx.filters().includeClosedOrFalse();
        return ctx.cached("snap.funds:" + includeClosed, () -> {
            List<Map<String, Object>> out = new ArrayList<>();
            FundOverviewDTO o = fundService.overview(includeClosed);
            for (FundOverviewDTO.AccountGroup a : o.getAccounts()) {
                for (FundOverviewDTO.Item fu : a.getFunds()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", fu.getId());
                    item.put("name", fu.getName());
                    item.put("type", fu.getType() != null ? fu.getType().name() : null);
                    item.put("accountId", a.getAccountId());
                    item.put("accountName", a.getAccountName());
                    item.put("balance", fu.getBalance());
                    item.put("targetAmount", fu.getTargetAmount());
                    item.put("progressPct", fu.getProgressPct());
                    item.put("monthSpent", fu.getMonthSpent());
                    item.put("locked", fu.isLocked());
                    item.put("closed", fu.isClosed());
                    item.put("negative", fu.getBalance() < 0);
                    out.add(item);
                }
                Map<String, Object> un = new LinkedHashMap<>();
                un.put("id", null);
                un.put("name", "Chưa phân bổ");
                un.put("type", UNALLOCATED);
                un.put("accountId", a.getAccountId());
                un.put("accountName", a.getAccountName());
                un.put("balance", a.getUnallocated());
                un.put("negative", a.getUnallocated() < 0);
                out.add(un);
            }
            return out;
        });
    }

    /** Số dư hiện tại của các quỹ. */
    private List<SeriesDTO> fundCurrent(QueryContext ctx, MetricRegistry.Metric metric) {
        AnalyticsFilters f = ctx.filters();
        Set<String> fundIds = ids(f.getFundIds());
        Set<String> fundTypes = new HashSet<>(nz(f.getFundTypes()));
        Set<String> accIds = ids(f.getAccountIds());
        boolean fundFiltered = !fundIds.isEmpty() || !fundTypes.isEmpty();
        Grouper g = new Grouper();
        for (Map<String, Object> i : fundItems(ctx)) {
            boolean unallocated = i.get("id") == null;
            if (!accIds.isEmpty() && !accIds.contains(i.get("accountId").toString())) continue;
            if (unallocated && fundFiltered) continue;
            if (!unallocated) {
                if (!fundIds.isEmpty() && !fundIds.contains(i.get("id").toString())) continue;
                if (!fundTypes.isEmpty() && !fundTypes.contains((String) i.get("type"))) continue;
            }
            long bal = ((Number) i.get("balance")).longValue();
            String key;
            String label;
            switch (ctx.groupBy()) {
                case "fund" -> {
                    key = unallocated ? UNALLOCATED + ":" + i.get("accountId") : i.get("id").toString();
                    label = unallocated ? "Chưa phân bổ – " + i.get("accountName") : (String) i.get("name");
                }
                case "fund_type" -> {
                    key = (String) i.get("type");
                    label = unallocated ? "Chưa phân bổ" : Names.FUND_TYPE.getOrDefault(key, key);
                }
                case "account" -> {
                    key = i.get("accountId").toString();
                    label = (String) i.get("accountName");
                }
                default -> {
                    key = null;
                    label = metric.label();
                }
            }
            g.add(key, label, bal, i);
        }
        return g.toSeries(metric.key());
    }

    /* ========================= Khoản vay ========================= */

    /** Tổng quan khoản nợ, lấy một lần cho cả lô. */
    DebtOverviewDTO debts(QueryContext ctx) {
        return ctx.cached("snap.debts", () -> loanService.overview(ctx.today()));
    }

    /** Số nợ hiện tại theo khoản. */
    private List<SeriesDTO> debtCurrent(QueryContext ctx, MetricRegistry.Metric metric) {
        Set<String> liab = ids(ctx.filters().getLiabilityIds());
        Grouper g = new Grouper();
        DebtOverviewDTO o = debts(ctx);
        if (o.getItems() != null) {
            for (DebtOverviewItemDTO d : o.getItems()) {
                if (!liab.isEmpty() && !liab.contains(d.getLiabilityId().toString())) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", d.getLiabilityId());
                item.put("name", d.getName());
                item.put("creditorType", d.getCreditorType());
                item.put("remaining", d.getRemaining());
                item.put("principalTotal", d.getPrincipalTotal());
                item.put("paidPrincipal", d.getPaidPrincipal());
                item.put("progressPct", d.getProgressPct());
                item.put("displayStatus", d.getDisplayStatus());
                item.put("nextDueDate", d.getNextDueDate());
                item.put("overdueDays", d.getOverdueDays());
                String key = "liability".equals(ctx.groupBy()) ? d.getLiabilityId().toString() : null;
                String label = "liability".equals(ctx.groupBy()) ? d.getName() : metric.label();
                g.add(key, label, d.getRemaining(), item);
            }
        }
        return g.toSeries(metric.key());
    }

    /* ========================= Tiện ích ========================= */

    /** Chuỗi chỉ có một số đếm. */
    private static SeriesDTO count(MetricRegistry.Metric metric, long n) {
        List<Number> v = new ArrayList<>();
        v.add(n);
        return new SeriesDTO(metric.key(), null, metric.label(), v);
    }

    /** Gom giá trị + items theo khóa nhóm, giữ thứ tự xuất hiện. */
    static final class Grouper {
        private final Map<String, Object[]> groups = new LinkedHashMap<>();

        @SuppressWarnings("unchecked")
        void add(String key, String label, long value, Map<String, Object> item) {
            String k = key == null ? "" : key;
            Object[] g = groups.computeIfAbsent(k, x -> new Object[]{label, 0L, new ArrayList<Map<String, Object>>()});
            g[1] = (Long) g[1] + value;
            ((List<Map<String, Object>>) g[2]).add(item);
        }

        @SuppressWarnings("unchecked")
        List<SeriesDTO> toSeries(String metric) {
            List<SeriesDTO> out = new ArrayList<>();
            if (groups.isEmpty()) {
                List<Number> v = new ArrayList<>();
                v.add(0L);
                out.add(new SeriesDTO(metric, null, null, v, new ArrayList<>()));
                return out;
            }
            for (Map.Entry<String, Object[]> e : groups.entrySet()) {
                List<Number> v = new ArrayList<>();
                v.add((Long) e.getValue()[1]);
                out.add(new SeriesDTO(metric, e.getKey().isEmpty() ? null : e.getKey(), (String) e.getValue()[0], v,
                        (List<Map<String, Object>>) e.getValue()[2]));
            }
            return out;
        }
    }

    /** Danh sách mã sang tập chuỗi, null thành rỗng. */
    private static Set<String> ids(List<UUID> l) {
        Set<String> s = new HashSet<>();
        if (l != null) l.forEach(u -> s.add(u.toString()));
        return s;
    }

    /** Giá trị null thành giá trị rỗng / 0. */
    private static <T> List<T> nz(List<T> l) {
        return l == null ? List.of() : l;
    }
}
