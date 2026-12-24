package com.familyfinance.analytics;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.AnalyticsQuery;
import com.familyfinance.service.analytics.MetricRegistry;
import com.familyfinance.service.analytics.PeriodMath;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 008 T008: ma trận chỉ số × chiều nhóm (data-model §5) và giới hạn khoảng (research R11). JUnit thuần. */
class MetricRegistryTest {

    private final MetricRegistry registry = new MetricRegistry();

    private static AnalyticsQuery q(String groupBy, String... metrics) {
        AnalyticsQuery q = new AnalyticsQuery();
        q.setId("t");
        q.setGroupBy(groupBy);
        q.setMetrics(new ArrayList<>(List.of(metrics)));
        return q;
    }

    private static String code(Runnable r) {
        try {
            r.run();
            return null;
        } catch (BusinessException e) {
            return e.getCode();
        }
    }

    @Test
    void validCombinations() {
        assertThat(code(() -> registry.validate(q("fund", "expense")))).isNull();
        assertThat(code(() -> registry.validate(q("time", "expense", "net_allocation", "savings_total")))).isNull();
        assertThat(code(() -> registry.validate(q("bank", "savings_detail")))).isNull();
        assertThat(code(() -> registry.validate(q("none", "fund_negative_count")))).isNull();
    }

    @Test
    void invalidCombinations() {
        assertThat(code(() -> registry.validate(q("owner", "current_balance")))).isEqualTo("ANALYTICS_INVALID_COMBINATION");
        assertThat(code(() -> registry.validate(q("time", "current_balance", "income")))).isEqualTo("ANALYTICS_INVALID_COMBINATION");
        assertThat(code(() -> registry.validate(q("account", "income", "account_balance"))))
                .as("FLOW + BALANCE chỉ ghép trên time").isEqualTo("ANALYTICS_INVALID_COMBINATION");
        assertThat(code(() -> registry.validate(q("time", "income", "expense", "allocation", "remaining"))))
                .isEqualTo("ANALYTICS_INVALID_COMBINATION");
        assertThat(code(() -> registry.validate(q("time", "no_such_metric")))).isEqualTo("ANALYTICS_UNKNOWN_METRIC");
        AnalyticsQuery day = q("time", "account_balance");
        day.setGranularity("DAY");
        assertThat(code(() -> registry.validate(day))).isEqualTo("ANALYTICS_INVALID_COMBINATION");
    }

    @Test
    void notAppliedFilters() {
        AnalyticsFilters f = new AnalyticsFilters();
        f.setOwner(List.of("WIFE"));
        var ms = registry.validate(q("time", "account_balance"));
        assertThat(registry.notAppliedFilters(ms, f)).containsExactly("owner");
        var flows = registry.validate(q("time", "expense"));
        assertThat(registry.notAppliedFilters(flows, f)).isEmpty();
    }

    @Test
    void periodLimitsAndBuckets() {
        YearMonth now = YearMonth.of(2026, 11);
        assertThat(code(() -> PeriodMath.resolve("MONTH", "2023-11", "2026-11", null, now))).isEqualTo("ANALYTICS_RANGE_INVALID");
        assertThat(PeriodMath.resolve("MONTH", "2023-12", "2026-11", null, now).length()).isEqualTo(36);
        assertThat(code(() -> PeriodMath.resolve("MONTH", "2026-11", "2026-10", null, now))).isEqualTo("ANALYTICS_RANGE_INVALID");
        assertThat(PeriodMath.resolve("YEAR", "2017-01", "2026-12", null, now).length()).isEqualTo(120);
        assertThat(code(() -> PeriodMath.resolve("DAY", null, null, null, now))).isEqualTo("ANALYTICS_RANGE_INVALID");

        PeriodMath.Range r = new PeriodMath.Range(YearMonth.of(2026, 2), YearMonth.of(2026, 7));
        assertThat(PeriodMath.periods(r, "QUARTER")).containsExactly("2026-Q1", "2026-Q2", "2026-Q3");
        assertThat(PeriodMath.shift(r, "PREVIOUS")).isEqualTo(new PeriodMath.Range(YearMonth.of(2025, 8), YearMonth.of(2026, 1)));
        assertThat(PeriodMath.shift(r, "YOY")).isEqualTo(new PeriodMath.Range(YearMonth.of(2025, 2), YearMonth.of(2025, 7)));
        assertThatThrownBy(() -> PeriodMath.parse("2026-13")).isInstanceOf(BusinessException.class);
    }
}
