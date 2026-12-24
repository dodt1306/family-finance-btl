package com.familyfinance.recurring;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.service.recurring.AmountPattern;
import com.familyfinance.service.recurring.PreviewRow;
import com.familyfinance.service.recurring.RecurringAmountCalculator;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 005 T003: số tiền theo chu kỳ (FR-006, SC-002). JUnit thuần — không Spring, không DB. */
class RecurringAmountCalculatorTest {

    static final AmountPattern SALARY = new AmountPattern(RecurringPatternType.CYCLIC, null,
            YearMonth.of(2026, 10), List.of(40_000_000L, 42_000_000L, 38_000_000L));

    @Test
    void cyclicSalary_matchesRuleFor24Months() {
        long[] expected = {40_000_000L, 42_000_000L, 38_000_000L};
        YearMonth m = YearMonth.of(2026, 10);
        for (int i = 0; i < 24; i++, m = m.plusMonths(1)) {
            assertThat(RecurringAmountCalculator.amountFor(SALARY, m)).as(m.toString()).contains(expected[i % 3]);
            assertThat(RecurringAmountCalculator.cycleIndex(SALARY, m)).as(m.toString()).isEqualTo(i % 3 + 1);
        }
        assertThat(RecurringAmountCalculator.amountFor(SALARY, YearMonth.of(2026, 12))).contains(38_000_000L);
        assertThat(RecurringAmountCalculator.amountFor(SALARY, YearMonth.of(2027, 1))).contains(40_000_000L);
    }

    @Test
    void fixed_sameEveryMonth() {
        AmountPattern rent = new AmountPattern(RecurringPatternType.FIXED, 8_000_000L, YearMonth.of(2026, 11), List.of());
        List<PreviewRow> rows = RecurringAmountCalculator.preview(rent, YearMonth.of(2026, 12), 6);
        assertThat(rows).hasSize(6).allMatch(r -> r.amount() == 8_000_000L && r.cycleIndex() == 1);
    }

    @Test
    void monthBeforeStart_hasNoAmount() {
        assertThat(RecurringAmountCalculator.amountFor(SALARY, YearMonth.of(2026, 9))).isEmpty();
        AmountPattern rent = new AmountPattern(RecurringPatternType.FIXED, 8_000_000L, YearMonth.of(2026, 11), List.of());
        assertThat(RecurringAmountCalculator.amountFor(rent, YearMonth.of(2026, 10))).isEmpty();
    }

    @Test
    void preview_returnsMonthAmountAndCycleIndex() {
        List<PreviewRow> rows = RecurringAmountCalculator.preview(SALARY, YearMonth.of(2026, 12), 4);
        assertThat(rows).extracting(PreviewRow::month)
                .containsExactly("2026-12", "2027-01", "2027-02", "2027-03");
        assertThat(rows).extracting(PreviewRow::amount)
                .containsExactly(38_000_000L, 40_000_000L, 42_000_000L, 38_000_000L);
        assertThat(rows).extracting(PreviewRow::cycleIndex).containsExactly(3, 1, 2, 3);
        // Tháng trước start bị bỏ qua.
        assertThat(RecurringAmountCalculator.preview(SALARY, YearMonth.of(2026, 9), 2))
                .extracting(PreviewRow::month).containsExactly("2026-10");
    }

    @Test
    void invalidPatterns_reportLine() {
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.CYCLIC, null,
                YearMonth.of(2026, 10), List.of(40_000_000L))))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("code", "RECURRING_INVALID_PATTERN");
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.CYCLIC, null,
                YearMonth.of(2026, 10), List.of(40_000_000L, 0L, 38_000_000L))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("dòng 2");
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.CYCLIC, null,
                YearMonth.of(2026, 10), Arrays.asList(40_000_000L, null))))
                .hasMessageContaining("dòng 2");
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.CYCLIC, null,
                YearMonth.of(2026, 10), List.of(1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L))))
                .hasFieldOrPropertyWithValue("code", "RECURRING_INVALID_PATTERN");
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.FIXED, 0L,
                YearMonth.of(2026, 10), List.of())))
                .hasFieldOrPropertyWithValue("code", "RECURRING_INVALID_PATTERN");
        assertThatThrownBy(() -> RecurringAmountCalculator.validate(new AmountPattern(RecurringPatternType.CYCLIC, null,
                null, List.of(1L, 2L))))
                .hasFieldOrPropertyWithValue("code", "RECURRING_INVALID_PATTERN");
        assertThat(RecurringAmountCalculator.isValid(SALARY)).isTrue();
    }
}
