package com.familyfinance.service.analytics;

import com.familyfinance.common.BusinessException;
import com.familyfinance.common.StoredProcedureErrors;
import com.familyfinance.dto.analytics.AnalyticsBatchRequest;
import com.familyfinance.dto.analytics.AnalyticsBatchResponse;
import com.familyfinance.dto.analytics.AnalyticsCatalogResponse;
import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.AnalyticsQuery;
import com.familyfinance.dto.analytics.AnalyticsResult;
import com.familyfinance.dto.analytics.ResultMeta;
import com.familyfinance.dto.analytics.SeriesDTO;
import com.familyfinance.repository.AnalyticsRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Chạy batch truy vấn chỉ số cho dashboard (research R3). Mỗi truy vấn độc lập: lỗi của một truy vấn trở thành
 * status ERROR với {code, message}, không làm hỏng các truy vấn khác (FR-008). Chỉ đọc.
 * Không bọc cả batch trong một transaction: mỗi lần đọc có transaction riêng, nên lỗi SQL của một truy vấn
 * không làm hỏng các truy vấn sau.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    public static final int MAX_QUERIES = 60;

    private final MetricRegistry registry;
    private final List<MetricSource> sources;
    private final AnalyticsRepo repo;
    private final Names names;
    private final FamilyContext familyContext;
    private final Clock clock;

    /** Danh mục chỉ số và giới hạn truy vấn. */
    public AnalyticsCatalogResponse catalog() {
        Map<String, Integer> limits = new LinkedHashMap<>();
        limits.put("maxMonthsMonthly", PeriodMath.MAX_MONTHS_MONTHLY);
        limits.put("maxMonthsCoarse", PeriodMath.MAX_MONTHS_COARSE);
        limits.put("maxQueriesPerBatch", MAX_QUERIES);
        limits.put("maxMetricsPerChart", 3);
        return new AnalyticsCatalogResponse(registry.infos(), registry.dimensionInfos(),
                List.of(PeriodMath.MONTH, PeriodMath.QUARTER, PeriodMath.YEAR, PeriodMath.DAY), limits);
    }

    /** Chạy các truy vấn trong lô, dùng chung bộ nhớ tạm. */
    public AnalyticsBatchResponse runBatch(AnalyticsBatchRequest request) {
        if (request.getQueries().size() > MAX_QUERIES) {
            throw new BusinessException("ANALYTICS_BATCH_TOO_LARGE",
                    "Một lần gọi tối đa " + MAX_QUERIES + " truy vấn");
        }
        UUID familyId = familyContext.getCurrentFamilyId();
        LocalDate today = LocalDate.now(clock);
        Map<String, Object> cache = QueryContext.newCache();
        List<AnalyticsResult> results = new ArrayList<>();
        for (AnalyticsQuery q : request.getQueries()) {
            results.add(runOne(familyId, today, q, cache));
        }
        return new AnalyticsBatchResponse(results);
    }

    /** Chạy một truy vấn; lỗi được trả trong kết quả, không ném ra ngoài. */
    AnalyticsResult runOne(UUID familyId, LocalDate today, AnalyticsQuery q, Map<String, Object> cache) {
        try {
            List<MetricRegistry.Metric> metrics = registry.validate(q);
            String granularity = q.granularityOrMonth();
            boolean snapshot = metrics.stream().allMatch(m -> m.kind() == MetricRegistry.Kind.SNAPSHOT);
            PeriodMath.Range range = snapshot
                    ? new PeriodMath.Range(YearMonth.from(today), YearMonth.from(today))
                    : PeriodMath.resolve(granularity, q.getFrom(), q.getTo(), q.getMonth(), YearMonth.from(today));

            ResultMeta meta = new ResultMeta();
            AnalyticsFilters filters = sanitize(familyId, q.filtersOrEmpty(), meta, cache);
            List<String> periods = snapshot ? null : PeriodMath.periods(range, granularity);

            QueryContext ctx = new QueryContext(familyId, q.groupByOrTime(), granularity, range,
                    periods == null ? List.of() : periods, filters, today, cache);

            AnalyticsResult r = new AnalyticsResult();
            r.setId(q.getId());
            r.setStatus("OK");
            r.setPeriods(periods);
            r.setNotApplied(new ArrayList<>(registry.notAppliedFilters(metrics, filters)));
            for (MetricRegistry.Metric m : metrics) {
                r.getSeries().addAll(sourceOf(m).fetch(ctx, m));
            }

            if (q.getCompare() != null) {
                boolean comparable = "time".equals(ctx.groupBy()) && !PeriodMath.DAY.equals(granularity)
                        && metrics.stream().allMatch(m ->
                        m.kind() == MetricRegistry.Kind.FLOW || m.kind() == MetricRegistry.Kind.BALANCE);
                if (comparable) {
                    r.setCompareSeries(compare(ctx, metrics, q.getCompare()));
                } else {
                    r.getNotApplied().add("compare");
                }
            }

            if (!snapshot) {
                meta.setClosedMonths(cachedClosedMonths(ctx));
                meta.setDerived(range.months().stream()
                        .anyMatch(m -> !meta.getClosedMonths().contains(m) && m.compareTo(ctx.untilKey()) <= 0));
            }
            r.setMeta(meta);
            return r;
        } catch (BusinessException e) {
            return AnalyticsResult.error(q.getId(), e.getCode(), e.getMessage());
        } catch (RuntimeException e) {
            var b = StoredProcedureErrors.find(e);
            if (b.isPresent()) {
                return AnalyticsResult.error(q.getId(), b.get().getCode(), b.get().getMessage());
            }
            log.warn("Analytics query {} failed", q.getId(), e);
            return AnalyticsResult.error(q.getId(), "ANALYTICS_QUERY_FAILED", "Không tính được số liệu của biểu đồ này");
        }
    }

    /** Chạy cùng các chỉ số trên khoảng dịch (PREVIOUS / YOY); chuỗi so sánh có cùng độ dài, cùng thứ tự kỳ. */
    private List<SeriesDTO> compare(QueryContext ctx, List<MetricRegistry.Metric> metrics, String compare) {
        PeriodMath.Range shifted = PeriodMath.shift(ctx.range(), compare);
        List<String> shiftedPeriods = PeriodMath.periods(shifted, ctx.granularity());
        QueryContext c2 = new QueryContext(ctx.familyId(), ctx.groupBy(), ctx.granularity(), shifted, shiftedPeriods,
                ctx.filters(), ctx.today(), ctx.cache());
        String suffix = "YOY".equals(compare) ? " (cùng kỳ năm trước)" : " (kỳ trước)";
        List<SeriesDTO> out = new ArrayList<>();
        for (MetricRegistry.Metric m : metrics) {
            for (SeriesDTO s : sourceOf(m).fetch(c2, m)) {
                List<Number> v = new ArrayList<>(s.getValues());
                while (v.size() < ctx.periods().size()) v.add(null);
                while (v.size() > ctx.periods().size()) v.remove(v.size() - 1);
                out.add(new SeriesDTO(s.getMetric(), s.getGroup(),
                        (s.getLabel() == null ? m.label() : s.getLabel()) + suffix, v, null));
            }
        }
        return out;
    }

    /** Nguồn số liệu phụ trách chỉ số. */
    private MetricSource sourceOf(MetricRegistry.Metric m) {
        return sources.stream().filter(s -> s.supports(m.key())).findFirst()
                .orElseThrow(() -> new BusinessException("ANALYTICS_UNKNOWN_METRIC", "Chỉ số chưa có nguồn số liệu: " + m.key()));
    }

    /**
     * Bỏ id trong bộ lọc không thuộc gia đình / không còn tồn tại, ghi vào meta.missingFilterIds (Edge Cases, FR-034).
     */
    private AnalyticsFilters sanitize(UUID familyId, AnalyticsFilters in, ResultMeta meta, Map<String, Object> cache) {
        QueryContext probe = new QueryContext(familyId, "time", PeriodMath.MONTH, null, List.of(), in, null, cache);
        Set<UUID> accounts = names.accounts(probe).keySet();
        Set<UUID> funds = names.funds(probe).keySet();
        Set<UUID> liabilities = names.liabilities(probe).keySet();

        AnalyticsFilters out = new AnalyticsFilters();
        out.setOwner(nz(in.getOwner()));
        out.setAccountTypes(nz(in.getAccountTypes()));
        out.setFundTypes(nz(in.getFundTypes()));
        out.setExpenseGroups(nz(in.getExpenseGroups()));
        out.setIncludeClosed(in.getIncludeClosed());
        out.setAccountIds(keep(in.getAccountIds(), accounts, meta));
        out.setFundIds(keep(in.getFundIds(), funds, meta));
        out.setLiabilityIds(keep(in.getLiabilityIds(), liabilities, meta));
        return out;
    }

    /** Giữ các mã còn tồn tại, mã đã mất được ghi vào meta. */
    private static List<UUID> keep(List<UUID> ids, Set<UUID> known, ResultMeta meta) {
        List<UUID> out = new ArrayList<>();
        if (ids == null) return out;
        for (UUID id : ids) {
            if (known.contains(id)) {
                out.add(id);
            } else {
                meta.getMissingFilterIds().add(id);
            }
        }
        // Mọi id đều không còn: giữ một id "không khớp" để kết quả rỗng thay vì bỏ lọc (không hiển thị nhầm toàn bộ).
        if (out.isEmpty() && !ids.isEmpty()) {
            out.add(new UUID(0, 0));
        }
        return out;
    }

    /** Các tháng đã chốt trong khoảng, lấy một lần cho cả lô. */
    private List<String> cachedClosedMonths(QueryContext ctx) {
        return ctx.cached("closed:" + ctx.range().fromKey() + ":" + ctx.range().toKey(),
                () -> repo.closedMonths(ctx.familyId(), ctx.range().fromKey(), ctx.range().toKey()));
    }

    /** Giá trị null thành giá trị rỗng / 0. */
    private static <T> List<T> nz(List<T> l) {
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }
}
