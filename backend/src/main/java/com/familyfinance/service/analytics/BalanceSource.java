package com.familyfinance.service.analytics;

import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.repository.AnalyticsRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chỉ số số dư cuối kỳ (BALANCE) và vào / ra theo tài khoản (FLOW từ sổ cái).
 * Nguồn: fn_account_balance_series (bản chốt cho tháng đã chốt, sổ cái cho tháng khác), fn_fund_balance_series,
 * fn_liability_balance_series (research R5). Tháng sau tháng hiện tại không có điểm (null).
 */
@Component
@RequiredArgsConstructor
public class BalanceSource implements MetricSource {

    private static final Set<String> SUPPORTED = Set.of(
            "account_balance", "savings_total", "balance_total", "total_assets", "total_advance", "net_worth",
            "fund_balance", "fund_total", "fund_unallocated", "debt_remaining", "account_flow_in", "account_flow_out");

    private final AnalyticsRepo repo;
    private final Names names;

    /** Số dư tài khoản cuối một tháng. */
    record AccRow(String month, UUID accountId, String type, long balance) {
    }

    /** Số dư quỹ cuối một tháng. */
    record FundRow(String month, UUID fundId, UUID accountId, String fundType, long balance) {
    }

    /** Số nợ còn lại cuối một tháng. */
    record DebtRow(String month, UUID liabilityId, long remaining) {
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
        return switch (key) {
            case "account_balance", "savings_total", "balance_total" -> accountMetric(ctx, metric);
            case "total_assets", "total_advance", "net_worth" -> netWorthMetric(ctx, metric);
            case "fund_balance", "fund_total", "fund_unallocated" -> fundMetric(ctx, metric);
            case "debt_remaining" -> debtMetric(ctx, metric);
            case "account_flow_in", "account_flow_out" -> accountFlowMetric(ctx, metric);
            default -> List.of();
        };
    }

    /* ========================= Tài khoản ========================= */

    /** Số dư tài khoản hoặc tổng tiết kiệm. */
    private List<SeriesDTO> accountMetric(QueryContext ctx, MetricRegistry.Metric metric) {
        AnalyticsFilters f = ctx.filters();
        String groupBy = ctx.groupBy();
        Set<String> accIds = metric.supportsFilter("account") ? ids(f.getAccountIds()) : Set.of();
        Set<String> accTypes = metric.supportsFilter("account_type") ? new HashSet<>(nz(f.getAccountTypes())) : Set.of();
        boolean savingsOnly = "savings_total".equals(metric.key());
        Map<UUID, Names.AccountInfo> info = names.accounts(ctx);

        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), true);
        Set<String> nonZero = new HashSet<>();
        for (AccRow r : accountRows(ctx)) {
            if (savingsOnly && !"SAVINGS".equals(r.type())) continue;
            if (!accIds.isEmpty() && !accIds.contains(r.accountId().toString())) continue;
            if (!accTypes.isEmpty() && !accTypes.contains(r.type())) continue;
            String group = switch (groupBy) {
                case "account" -> r.accountId().toString();
                case "account_type" -> r.type();
                default -> null;
            };
            if ("account".equals(groupBy) && !f.includeClosedOrFalse()) {
                Names.AccountInfo a = info.get(r.accountId());
                if (a != null && a.closed()) continue;
            }
            if (r.balance() != 0 && group != null) nonZero.add(group);
            acc.setBalance(group, PeriodMath.bucket(r.month(), ctx.granularity()), r.month(), r.balance());
        }
        if ("time".equals(groupBy)) {
            return List.of(acc.single(metric.key(), metric.label()));
        }
        List<SeriesDTO> out = new ArrayList<>();
        for (SeriesDTO s : acc.toSeries(metric.key(), metric.label(), g -> names.label(ctx, groupBy, g))) {
            // Bỏ nhóm toàn 0 (ví dụ tài khoản chưa từng có giao dịch) để biểu đồ gọn.
            if (nonZero.contains(s.getGroup())) out.add(s);
        }
        return out;
    }

    /** Tổng tài sản / tạm ứng / tài sản ròng — cùng định nghĩa thẻ của trang Tài khoản (007). */
    private List<SeriesDTO> netWorthMetric(QueryContext ctx, MetricRegistry.Metric metric) {
        SeriesAccumulator assets = new SeriesAccumulator(ctx.periods(), true);
        SeriesAccumulator advance = new SeriesAccumulator(ctx.periods(), true);
        for (AccRow r : accountRows(ctx)) {
            String period = PeriodMath.bucket(r.month(), ctx.granularity());
            long a = 0;
            long adv = 0;
            if ("ADVANCE".equals(r.type()) && r.balance() < 0) {
                adv = r.balance();
            } else if (r.balance() > 0) {
                a = r.balance();
            }
            assets.setBalance(null, period, r.month(), a);
            advance.setBalance(null, period, r.month(), adv);
        }
        SeriesAccumulator debt = new SeriesAccumulator(ctx.periods(), true);
        for (DebtRow r : debtRows(ctx)) {
            debt.setBalance(null, PeriodMath.bucket(r.month(), ctx.granularity()), r.month(), r.remaining());
        }
        Number[] as = assets.rowOf(null);
        Number[] ad = advance.rowOf(null);
        Number[] de = debt.rowOf(null);
        List<Number> v = new ArrayList<>();
        for (int i = 0; i < ctx.periods().size(); i++) {
            if (as[i] == null && ad[i] == null) {
                v.add(null);
                continue;
            }
            long a = as[i] == null ? 0 : as[i].longValue();
            long b = ad[i] == null ? 0 : ad[i].longValue();
            long d = de[i] == null ? 0 : de[i].longValue();
            v.add(switch (metric.key()) {
                case "total_assets" -> a;
                case "total_advance" -> b;
                default -> a + b - d;
            });
        }
        return List.of(new SeriesDTO(metric.key(), null, metric.label(), v));
    }

    /* ========================= Quỹ ========================= */

    /** Số dư quỹ, tổng quỹ và phần chưa phân bổ. */
    private List<SeriesDTO> fundMetric(QueryContext ctx, MetricRegistry.Metric metric) {
        AnalyticsFilters f = ctx.filters();
        String groupBy = ctx.groupBy();
        Set<String> fundIds = metric.supportsFilter("fund") ? ids(f.getFundIds()) : Set.of();
        Set<String> fundTypes = metric.supportsFilter("fund_type") ? new HashSet<>(nz(f.getFundTypes())) : Set.of();
        Set<String> accIds = metric.supportsFilter("account") ? ids(f.getAccountIds()) : Set.of();
        Map<UUID, Names.FundInfo> info = names.funds(ctx);
        String key = metric.key();

        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), true);
        Set<String> nonZero = new HashSet<>();
        for (FundRow r : fundRows(ctx)) {
            boolean unallocated = r.fundId() == null;
            if ("fund_unallocated".equals(key) != unallocated) continue;
            if (!accIds.isEmpty() && !accIds.contains(r.accountId().toString())) continue;
            if (!unallocated) {
                if (!fundIds.isEmpty() && !fundIds.contains(r.fundId().toString())) continue;
                if (!fundTypes.isEmpty() && !fundTypes.contains(r.fundType())) continue;
                if ("fund".equals(groupBy) && !f.includeClosedOrFalse()) {
                    Names.FundInfo fi = info.get(r.fundId());
                    if (fi != null && fi.closed()) continue;
                }
            }
            String group = switch (groupBy) {
                case "fund" -> r.fundId().toString();
                case "fund_type" -> r.fundType();
                case "account" -> r.accountId().toString();
                default -> null;
            };
            if (r.balance() != 0 && group != null) nonZero.add(group);
            acc.setBalance(group, PeriodMath.bucket(r.month(), ctx.granularity()), r.month(), r.balance());
        }
        if ("time".equals(groupBy)) {
            return List.of(acc.single(key, metric.label()));
        }
        List<SeriesDTO> out = new ArrayList<>();
        for (SeriesDTO s : acc.toSeries(key, metric.label(), g -> names.label(ctx, groupBy, g))) {
            if (nonZero.contains(s.getGroup()) || "fund".equals(groupBy)) out.add(s);
        }
        return out;
    }

    /* ========================= Dư nợ ========================= */

    /** Số nợ còn lại. */
    private List<SeriesDTO> debtMetric(QueryContext ctx, MetricRegistry.Metric metric) {
        Set<String> liab = ids(ctx.filters().getLiabilityIds());
        String groupBy = ctx.groupBy();
        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), true);
        Set<String> nonZero = new HashSet<>();
        for (DebtRow r : debtRows(ctx)) {
            if (!liab.isEmpty() && !liab.contains(r.liabilityId().toString())) continue;
            String group = "liability".equals(groupBy) ? r.liabilityId().toString() : null;
            if (r.remaining() != 0 && group != null) nonZero.add(group);
            acc.setBalance(group, PeriodMath.bucket(r.month(), ctx.granularity()), r.month(), r.remaining());
        }
        if ("time".equals(groupBy)) {
            return List.of(acc.single(metric.key(), metric.label()));
        }
        return acc.toSeries(metric.key(), metric.label(), g -> names.label(ctx, groupBy, g)).stream()
                .filter(s -> nonZero.contains(s.getGroup())).toList();
    }

    /* ========================= Vào / ra theo tài khoản ========================= */

    /** Tiền vào hoặc ra khỏi tài khoản. */
    private List<SeriesDTO> accountFlowMetric(QueryContext ctx, MetricRegistry.Metric metric) {
        AnalyticsFilters f = ctx.filters();
        String groupBy = ctx.groupBy();
        Set<String> accIds = ids(f.getAccountIds());
        Set<String> accTypes = new HashSet<>(nz(f.getAccountTypes()));
        boolean in = "account_flow_in".equals(metric.key());
        SeriesAccumulator acc = new SeriesAccumulator(ctx.periods(), false);
        List<Object[]> rows = ctx.cached("balance.accflow:" + ctx.range().fromKey() + ":" + ctx.range().toKey(),
                () -> repo.accountFlows(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey()));
        for (Object[] r : rows) {
            UUID id = (UUID) r[1];
            String type = (String) r[2];
            if (!accIds.isEmpty() && !accIds.contains(id.toString())) continue;
            if (!accTypes.isEmpty() && !accTypes.contains(type)) continue;
            String group = switch (groupBy) {
                case "account" -> id.toString();
                case "account_type" -> type;
                default -> null;
            };
            acc.add(group, PeriodMath.bucket((String) r[0], ctx.granularity()), FlowSource.num(in ? r[3] : r[4]));
        }
        if ("time".equals(groupBy)) {
            return List.of(acc.single(metric.key(), metric.label()));
        }
        return acc.toSeries(metric.key(), metric.label(), g -> names.label(ctx, groupBy, g));
    }

    /* ========================= Đọc dữ liệu (cache theo khoảng) ========================= */

    /** Số dư tài khoản theo tháng từ CSDL, có lưu tạm. */
    private List<AccRow> accountRows(QueryContext ctx) {
        return ctx.cached("balance.acc:" + ctx.range().fromKey() + ":" + ctx.range().toKey(), () -> {
            List<AccRow> out = new ArrayList<>();
            if (ctx.range().from().isAfter(ctx.thisMonth())) return out;
            for (Object[] r : repo.accountBalanceSeries(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey(),
                    ctx.untilKey())) {
                out.add(new AccRow((String) r[0], (UUID) r[1], (String) r[2], FlowSource.num(r[3])));
            }
            return out;
        });
    }

    /** Số dư quỹ theo tháng từ CSDL, có lưu tạm. */
    private List<FundRow> fundRows(QueryContext ctx) {
        return ctx.cached("balance.fund:" + ctx.range().fromKey() + ":" + ctx.range().toKey(), () -> {
            List<FundRow> out = new ArrayList<>();
            if (ctx.range().from().isAfter(ctx.thisMonth())) return out;
            for (Object[] r : repo.fundBalanceSeries(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey(),
                    ctx.untilKey())) {
                out.add(new FundRow((String) r[0], (UUID) r[1], (UUID) r[2], (String) r[3], FlowSource.num(r[4])));
            }
            return out;
        });
    }

    /** Số nợ theo tháng từ CSDL, có lưu tạm. */
    private List<DebtRow> debtRows(QueryContext ctx) {
        return ctx.cached("balance.debt:" + ctx.range().fromKey() + ":" + ctx.range().toKey(), () -> {
            List<DebtRow> out = new ArrayList<>();
            if (ctx.range().from().isAfter(ctx.thisMonth())) return out;
            for (Object[] r : repo.liabilityBalanceSeries(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey(),
                    ctx.untilKey())) {
                out.add(new DebtRow((String) r[0], (UUID) r[1], FlowSource.num(r[3])));
            }
            return out;
        });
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
