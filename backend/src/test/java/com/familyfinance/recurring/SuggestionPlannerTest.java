package com.familyfinance.recurring;

import com.familyfinance.domain.enumtype.DecisionStatus;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.domain.enumtype.SuggestionStatus;
import com.familyfinance.service.recurring.AmountPattern;
import com.familyfinance.service.recurring.PlannerItem;
import com.familyfinance.service.recurring.SuggestionPlanner;
import com.familyfinance.service.recurring.TxLink;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 005 T004: ngày gợi ý, tháng đủ điều kiện, trạng thái suy ra (data-model 5a). JUnit thuần. */
class SuggestionPlannerTest {

    static final AmountPattern SALARY = new AmountPattern(RecurringPatternType.CYCLIC, null,
            YearMonth.of(2026, 10), List.of(40_000_000L, 42_000_000L, 38_000_000L));

    private static PlannerItem item(int day, String firstMonth, boolean active, boolean archived) {
        return new PlannerItem(SALARY, day, YearMonth.parse(firstMonth), active, archived);
    }

    @Test
    void suggestedDate_clampsToMonthEnd() {
        assertThat(SuggestionPlanner.suggestedDate(YearMonth.of(2027, 2), 31)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(SuggestionPlanner.suggestedDate(YearMonth.of(2028, 2), 31)).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(SuggestionPlanner.suggestedDate(YearMonth.of(2026, 11), 31)).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(SuggestionPlanner.suggestedDate(YearMonth.of(2026, 12), 5)).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void eligibleMonths_fromFirstMonthUntilToday() {
        PlannerItem salary = item(5, "2026-11", true, false);
        assertThat(SuggestionPlanner.eligibleMonths(salary, LocalDate.of(2026, 12, 4)))
                .containsExactly(YearMonth.of(2026, 11));
        assertThat(SuggestionPlanner.eligibleMonths(salary, LocalDate.of(2026, 12, 5)))
                .containsExactly(YearMonth.of(2026, 11), YearMonth.of(2026, 12));
        // Trước tháng bắt đầu chu kỳ: không có số tiền nên không có gợi ý.
        PlannerItem early = item(1, "2026-08", true, false);
        assertThat(SuggestionPlanner.eligibleMonths(early, LocalDate.of(2026, 10, 20)))
                .containsExactly(YearMonth.of(2026, 10));
    }

    @Test
    void pausedOrArchived_hasNoMonths() {
        assertThat(SuggestionPlanner.eligibleMonths(item(5, "2026-11", false, false), LocalDate.of(2026, 12, 20))).isEmpty();
        assertThat(SuggestionPlanner.eligibleMonths(item(5, "2026-11", true, true), LocalDate.of(2026, 12, 20))).isEmpty();
    }

    @Test
    void status_followsPriorityTable() {
        // Giao dịch ACTIVE có recurring_item_id + tháng (dữ liệu cũ) -> ACCEPTED
        assertThat(SuggestionPlanner.status(true, null, false)).isEqualTo(SuggestionStatus.ACCEPTED);
        // Quyết định ACCEPTED + giao dịch hiệu lực -> ACCEPTED
        assertThat(SuggestionPlanner.status(false, DecisionStatus.ACCEPTED, true)).isEqualTo(SuggestionStatus.ACCEPTED);
        // SKIPPED -> SKIPPED
        assertThat(SuggestionPlanner.status(false, DecisionStatus.SKIPPED, false)).isEqualTo(SuggestionStatus.SKIPPED);
        // ACCEPTED nhưng cả chuỗi đã hủy -> PENDING (FR-019)
        assertThat(SuggestionPlanner.status(false, DecisionStatus.ACCEPTED, false)).isEqualTo(SuggestionStatus.PENDING);
        // Không có gì -> PENDING
        assertThat(SuggestionPlanner.status(false, null, false)).isEqualTo(SuggestionStatus.PENDING);
    }

    @Test
    void effectiveTransaction_followsAdjustmentChain() {
        UUID t1 = UUID.randomUUID();
        UUID t2 = UUID.randomUUID();
        UUID t3 = UUID.randomUUID();
        Map<UUID, TxLink> links = Map.of(
                t1, new TxLink(t1, false, null),
                t2, new TxLink(t2, false, t1),
                t3, new TxLink(t3, true, t2));
        assertThat(SuggestionPlanner.effectiveTransaction(t1, links)).contains(t3);
        assertThat(SuggestionPlanner.effectiveTransaction(t3, links)).contains(t3);

        Map<UUID, TxLink> voided = Map.of(t1, new TxLink(t1, false, null), t2, new TxLink(t2, false, t1));
        assertThat(SuggestionPlanner.effectiveTransaction(t1, voided)).isEmpty();
    }

    @Test
    void changingSuggestionDay_appliesToPendingOnly() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        // Đổi từ ngày 5 sang 20: tháng 12 chưa tới ngày gợi ý -> ẩn.
        assertThat(SuggestionPlanner.eligibleMonths(item(5, "2026-12", true, false), today))
                .containsExactly(YearMonth.of(2026, 12));
        assertThat(SuggestionPlanner.eligibleMonths(item(20, "2026-12", true, false), today)).isEmpty();
        // Đổi sang ngày 3: hiện ngay.
        assertThat(SuggestionPlanner.eligibleMonths(item(3, "2026-12", true, false), today))
                .containsExactly(YearMonth.of(2026, 12));
        // Quyết định đã có không phụ thuộc ngày gợi ý: trạng thái chỉ suy từ quyết định / giao dịch.
        assertThat(SuggestionPlanner.status(false, DecisionStatus.SKIPPED, false)).isEqualTo(SuggestionStatus.SKIPPED);
    }
}
