package com.familyfinance.savings;

import com.familyfinance.service.savings.SavingsCalculator;
import com.familyfinance.service.savings.SavingsCalculator.Status;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 007 T082: ngày đáo hạn, lãi dự kiến, trạng thái sổ tiết kiệm (không cần Docker). */
class SavingsCalculatorTest {

    private static final BigDecimal RATE = new BigDecimal("5");

    @Test
    void specExample_100m_5pct_6months() {
        var r = SavingsCalculator.compute(100_000_000L, LocalDate.of(2026, 6, 1), 6, RATE, LocalDate.of(2026, 11, 18));
        assertThat(r.maturityDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(r.days()).isEqualTo(183);
        assertThat(r.expectedInterest()).isEqualTo(2_506_849L);
        assertThat(r.status()).isEqualTo(Status.DUE_SOON);
        assertThat(r.daysToMaturity()).isEqualTo(13);
    }

    @Test
    void maturedOnMaturityDayAndAfter() {
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2026, 6, 1), 6, RATE, LocalDate.of(2026, 12, 1))
                .status()).isEqualTo(Status.MATURED);
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2026, 6, 1), 6, RATE, LocalDate.of(2027, 1, 1))
                .status()).isEqualTo(Status.MATURED);
    }

    @Test
    void activeWhenMoreThan30DaysLeft() {
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2026, 6, 1), 12, RATE, LocalDate.of(2026, 11, 18))
                .status()).isEqualTo(Status.ACTIVE);
    }

    @Test
    void missingDataGivesNone() {
        var r = SavingsCalculator.compute(1_000L, null, 6, RATE, LocalDate.of(2026, 11, 18));
        assertThat(r.status()).isEqualTo(Status.NONE);
        assertThat(r.maturityDate()).isNull();
        assertThat(r.expectedInterest()).isNull();
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2026, 6, 1), null, RATE, LocalDate.of(2026, 11, 18))
                .status()).isEqualTo(Status.NONE);
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2026, 6, 1), 6, null, LocalDate.of(2026, 11, 18))
                .status()).isEqualTo(Status.NONE);
    }

    @Test
    void endOfMonthDepositUsesPlusMonths() {
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2027, 1, 31), 1, RATE, LocalDate.of(2027, 1, 31))
                .maturityDate()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(SavingsCalculator.compute(1_000L, LocalDate.of(2028, 1, 31), 1, RATE, LocalDate.of(2028, 1, 31))
                .maturityDate()).isEqualTo(LocalDate.of(2028, 2, 29));
    }
}
