package com.familyfinance.loan;

import com.familyfinance.domain.enumtype.LoanTermChangeKind;
import com.familyfinance.service.loan.Installment;
import com.familyfinance.service.loan.LoanSchedule;
import com.familyfinance.service.loan.LoanScheduleCalculator;
import com.familyfinance.service.loan.LoanScheduleInput;
import com.familyfinance.service.loan.PrincipalPayment;
import com.familyfinance.service.loan.TermChange;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 004 T004: kiểm chứng tính lịch tới từng đồng với khoản vay mẫu LD2617555608 (research R1).
 * JUnit thuần — không Spring, không DB, không Docker.
 */
class LoanScheduleCalculatorTest {

    static final long LOAN = 2_000_000_000L;
    static final LocalDate LOAN_DATE = LocalDate.of(2026, 6, 24);
    static final LocalDate MATURITY = LocalDate.of(2059, 7, 24);
    static final BigDecimal RATE = new BigDecimal("4.16");
    static final long PRINCIPAL = 5_038_000L;

    private static List<TermChange> initial(BigDecimal rate) {
        List<TermChange> c = new ArrayList<>();
        c.add(new TermChange(LoanTermChangeKind.RATE, rate, LOAN_DATE));
        c.add(new TermChange(LoanTermChangeKind.INSTALLMENT_PRINCIPAL, BigDecimal.valueOf(PRINCIPAL), LOAN_DATE));
        return c;
    }

    private static LoanScheduleInput fromStart(List<TermChange> changes, LocalDate today) {
        return new LoanScheduleInput(LOAN, LOAN_DATE, MATURITY, 24, LOAN, null, changes, List.of(), today);
    }

    /** Khoản vay mẫu đang trả dở: dư nợ 1.974.810.000 sau kỳ 24/11/2026. */
    private static LoanScheduleInput tracked(List<TermChange> changes, List<PrincipalPayment> events, LocalDate today) {
        return new LoanScheduleInput(LOAN, LOAN_DATE, MATURITY, 24, 1_974_810_000L,
                LocalDate.of(2026, 11, 24), changes, events, today);
    }

    private static long interest(long balance, String rate, int days) {
        return BigDecimal.valueOf(balance).multiply(new BigDecimal(rate)).multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(36_500), 0, RoundingMode.HALF_UP).longValueExact();
    }

    private static Installment no(LoanSchedule s, int n) {
        return s.installments().stream().filter(i -> i.installmentNo() == n).findFirst().orElseThrow();
    }

    @Test
    void a_fullScheduleFromLoanDate() {
        LoanSchedule s = LoanScheduleCalculator.calculate(fromStart(initial(RATE), LOAN_DATE));

        assertThat(LoanScheduleCalculator.installmentCount(LOAN_DATE, MATURITY)).isEqualTo(397);
        assertThat(LoanScheduleCalculator.defaultInstallmentPrincipal(LOAN, 397)).isEqualTo(PRINCIPAL);
        assertThat(s.installments()).hasSize(397);
        assertThat(s.installments().subList(0, 396)).allMatch(i -> i.principal() == PRINCIPAL);

        Installment first = no(s, 1);
        assertThat(first.dueDate()).isEqualTo(LocalDate.of(2026, 7, 24));
        assertThat(first.interestDays()).isEqualTo(30);
        assertThat(first.interest()).isEqualTo(interest(LOAN, "4.16", 30)).isEqualTo(6_838_356L);

        Installment last = no(s, 397);
        assertThat(last.dueDate()).isEqualTo(MATURITY);
        assertThat(last.principal()).isEqualTo(LOAN - 396 * PRINCIPAL);
        assertThat(last.closingBalance()).isZero();
        assertThat(no(s, 5).closingBalance()).isEqualTo(1_974_810_000L);
    }

    @Test
    void b_trackingStartMidLoan_matchesBankToTheDong() {
        LoanSchedule s = LoanScheduleCalculator.calculate(
                tracked(initial(RATE), List.of(), LocalDate.of(2026, 12, 2)));

        assertThat(s.accruedDays()).isEqualTo(8);
        assertThat(s.accruedInterest()).isEqualTo(1_800_594L);

        Installment k6 = no(s, 6);
        assertThat(k6.dueDate()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(k6.beforeTracking()).isFalse();
        assertThat(k6.openingBalance()).isEqualTo(1_974_810_000L);
        assertThat(k6.principal()).isEqualTo(5_038_000L);
        assertThat(k6.interest()).isEqualTo(6_752_227L);
        assertThat(k6.total()).isEqualTo(11_790_227L);
        assertThat(k6.closingBalance()).isEqualTo(1_969_772_000L);

        assertThat(s.installments()).filteredOn(Installment::beforeTracking).hasSize(5);
        assertThat(s.installments()).filteredOn(i -> !i.beforeTracking()).hasSize(392);
        assertThat(s.installments().get(s.installments().size() - 1).closingBalance()).isZero();
    }

    @Test
    void c_paymentDay31_clampsToMonthEnd() {
        LocalDate loanDate = LocalDate.of(2027, 1, 31);
        List<TermChange> c = List.of(
                new TermChange(LoanTermChangeKind.RATE, RATE, loanDate),
                new TermChange(LoanTermChangeKind.INSTALLMENT_PRINCIPAL, BigDecimal.valueOf(10_000_000), loanDate));
        LoanSchedule s = LoanScheduleCalculator.calculate(new LoanScheduleInput(
                120_000_000L, loanDate, LocalDate.of(2027, 12, 31), 31, 120_000_000L, null, c, List.of(), loanDate));

        assertThat(no(s, 1).dueDate()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(no(s, 1).interestDays()).isEqualTo(28);
        assertThat(no(s, 2).dueDate()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(no(s, 3).dueDate()).isEqualTo(LocalDate.of(2027, 4, 30));
        assertThat(no(s, 4).dueDate()).isEqualTo(LocalDate.of(2027, 5, 31));
        assertThat(s.installments()).hasSize(11);
    }

    @Test
    void d_rateChangeInsideInstallment_splitsInterestBySegment() {
        List<TermChange> c = initial(RATE);
        c.add(new TermChange(LoanTermChangeKind.RATE, new BigDecimal("6.5"), LocalDate.of(2026, 12, 10)));
        LoanSchedule s = LoanScheduleCalculator.calculate(tracked(c, List.of(), LocalDate.of(2026, 12, 2)));

        BigDecimal expected = BigDecimal.valueOf(1_974_810_000L)
                .multiply(new BigDecimal("4.16").multiply(BigDecimal.valueOf(16))
                        .add(new BigDecimal("6.5").multiply(BigDecimal.valueOf(14))))
                .divide(BigDecimal.valueOf(36_500), 0, RoundingMode.HALF_UP);
        assertThat(no(s, 6).interest()).isEqualTo(expected.longValueExact()).isEqualTo(8_524_687L);
        // Kỳ sau dùng trọn lãi suất mới.
        assertThat(no(s, 7).interest()).isEqualTo(interest(1_969_772_000L, "6.5", 31));
    }

    @Test
    void e_prepaymentShortenTerm_interestBySegmentAndFewerInstallments() {
        LocalDate prepayDate = LocalDate.of(2026, 12, 10);
        LoanSchedule s = LoanScheduleCalculator.calculate(tracked(initial(RATE),
                List.of(new PrincipalPayment(prepayDate, 100_000_000L)), LocalDate.of(2026, 12, 2)));

        BigDecimal expected = BigDecimal.valueOf(1_974_810_000L).multiply(BigDecimal.valueOf(16))
                .add(BigDecimal.valueOf(1_874_810_000L).multiply(BigDecimal.valueOf(14)))
                .multiply(new BigDecimal("4.16"))
                .divide(BigDecimal.valueOf(36_500), 0, RoundingMode.HALF_UP);
        Installment k6 = no(s, 6);
        assertThat(k6.interest()).isEqualTo(expected.longValueExact());
        assertThat(k6.principal()).isEqualTo(PRINCIPAL);
        assertThat(k6.closingBalance()).isEqualTo(1_874_810_000L - PRINCIPAL);

        long remainingCount = s.installments().stream().filter(i -> !i.beforeTracking()).count();
        assertThat(remainingCount).isLessThan(392);
        Installment last = s.installments().get(s.installments().size() - 1);
        assertThat(last.dueDate()).isBefore(MATURITY);
        assertThat(last.closingBalance()).isZero();
        assertThat(s.installments().stream().filter(i -> !i.beforeTracking()).mapToLong(Installment::principal).sum())
                .isEqualTo(1_874_810_000L);
    }

    @Test
    void f_prepaymentReduceInstallment_keepsMaturity() {
        LocalDate prepayDate = LocalDate.of(2026, 12, 10);
        long after = 1_874_810_000L;
        int left = LoanScheduleCalculator.installmentsDueAfter(LOAN_DATE, MATURITY, 24, prepayDate);
        assertThat(left).isEqualTo(392);
        long newPrincipal = LoanScheduleCalculator.defaultInstallmentPrincipal(after, left);
        assertThat(newPrincipal).isEqualTo(4_783_000L);

        List<TermChange> c = initial(RATE);
        c.add(new TermChange(LoanTermChangeKind.INSTALLMENT_PRINCIPAL, BigDecimal.valueOf(newPrincipal), prepayDate));
        LoanSchedule s = LoanScheduleCalculator.calculate(tracked(c,
                List.of(new PrincipalPayment(prepayDate, 100_000_000L)), LocalDate.of(2026, 12, 2)));

        assertThat(no(s, 6).principal()).isEqualTo(4_783_000L);
        Installment last = s.installments().get(s.installments().size() - 1);
        assertThat(last.dueDate()).isEqualTo(MATURITY);
        assertThat(last.installmentNo()).isEqualTo(397);
        assertThat(last.principal()).isEqualTo(after - 391 * 4_783_000L);
        assertThat(last.closingBalance()).isZero();
    }

    @Test
    void g_zeroRate_noInterest() {
        LoanSchedule s = LoanScheduleCalculator.calculate(fromStart(initial(BigDecimal.ZERO), LocalDate.of(2026, 8, 1)));
        assertThat(s.installments()).allMatch(i -> i.interest() == 0);
        assertThat(s.accruedInterest()).isZero();
    }
}
