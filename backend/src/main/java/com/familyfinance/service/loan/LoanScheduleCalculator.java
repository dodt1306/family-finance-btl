package com.familyfinance.service.loan;

import com.familyfinance.domain.enumtype.LoanTermChangeKind;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * Tính lịch trả dư nợ giảm dần (research R1, R2). Lớp thuần: không Spring, không DB.
 * <ul>
 *   <li>Kỳ đầu = tháng sau tháng vay; kỳ cuối = tháng của ngày đến hạn cuối; ngày đến hạn = ngày trả
 *       hằng tháng, kẹp về cuối tháng.</li>
 *   <li>Lãi một kỳ = Σ đoạn [a, b) của dư nợ × lãi suất × số ngày / 365, làm tròn HALF_UP một lần cho
 *       cả kỳ. Đoạn bị cắt tại ngày đổi lãi suất và ngày có biến động dư nợ (trả trước, điều chỉnh).</li>
 *   <li>Gốc mỗi kỳ = giá trị INSTALLMENT_PRINCIPAL hiệu lực tại ngày đến hạn; kỳ cuối = phần còn lại.</li>
 * </ul>
 */
public final class LoanScheduleCalculator {

    private static final BigDecimal DAYS_X_PERCENT = BigDecimal.valueOf(36_500);

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private LoanScheduleCalculator() {
    }

    /** Số kỳ: tháng sau tháng vay đến tháng của ngày đến hạn cuối, tính cả hai đầu. */
    public static int installmentCount(LocalDate loanDate, LocalDate maturityDate) {
        long months = ChronoUnit.MONTHS.between(YearMonth.from(loanDate), YearMonth.from(maturityDate));
        return (int) Math.max(months, 0);
    }

    /** ceil(số tiền / số kỳ / 1.000) × 1.000. */
    public static long defaultInstallmentPrincipal(long amount, int installments) {
        if (installments <= 0) {
            return amount;
        }
        long unit = installments * 1_000L;
        return ((amount + unit - 1) / unit) * 1_000L;
    }

    /** Ngày đến hạn kỳ n (1..N): ngày trả hằng tháng của tháng vay + n, kẹp về cuối tháng. */
    public static LocalDate dueDate(LocalDate loanDate, int paymentDay, int n) {
        YearMonth ym = YearMonth.from(loanDate).plusMonths(n);
        return ym.atDay(Math.min(paymentDay, ym.lengthOfMonth()));
    }

    /** Số kỳ có ngày đến hạn sau ngày date (dùng khi trả trước kiểu giảm số trả mỗi kỳ, research R6). */
    public static int installmentsDueAfter(LocalDate loanDate, LocalDate maturityDate, int paymentDay, LocalDate date) {
        int n = installmentCount(loanDate, maturityDate);
        int count = 0;
        for (int k = 1; k <= n; k++) {
            if (due(loanDate, maturityDate, paymentDay, k, n).isAfter(date)) {
                count++;
            }
        }
        return count;
    }

    /** Ngày đến hạn kỳ k; kỳ cuối là ngày đáo hạn. */
    private static LocalDate due(LocalDate loanDate, LocalDate maturity, int paymentDay, int k, int n) {
        return k == n ? maturity : dueDate(loanDate, paymentDay, k);
    }

    /** Tính lịch trả từng kỳ theo dư nợ giảm dần, lãi suất và gốc thay đổi theo ngày hiệu lực. */
    public static LoanSchedule calculate(LoanScheduleInput in) {
        int n = installmentCount(in.loanDate(), in.maturityDate());
        List<TermChange> rates = sorted(in.changes(), LoanTermChangeKind.RATE);
        List<TermChange> principals = sorted(in.changes(), LoanTermChangeKind.INSTALLMENT_PRINCIPAL);
        List<PrincipalPayment> events = in.balanceEvents() == null ? List.of()
                : in.balanceEvents().stream().sorted(Comparator.comparing(PrincipalPayment::date)).toList();
        long defaultPrincipal = defaultInstallmentPrincipal(in.loanAmount(), n);
        LocalDate tracking = in.trackingStartDueDate();
        LocalDate today = in.today();

        List<Installment> out = new ArrayList<>(n);
        long balance = tracking != null ? in.loanAmount() : in.trackingStartBalance();
        boolean trackingStarted = tracking == null;
        int ev = 0;
        long accrued = 0;
        int accruedDays = 0;
        LocalDate prevDue = in.loanDate();

        for (int k = 1; k <= n; k++) {
            LocalDate a = prevDue;
            LocalDate b = due(in.loanDate(), in.maturityDate(), in.paymentDay(), k, n);
            boolean before = tracking != null && !b.isAfter(tracking);

            if (!before && !trackingStarted) {
                balance = in.trackingStartBalance();
                trackingStarted = true;
            }
            if (!before) {
                // Biến động có ngày <= đầu kỳ: áp vào dư nợ trước khi tính kỳ.
                while (ev < events.size() && !events.get(ev).date().isAfter(a)) {
                    balance = Math.max(0, balance - events.get(ev).amount());
                    ev++;
                }
            }
            long opening = balance;

            // Điểm cắt đoạn trong (a, b).
            TreeSet<LocalDate> cuts = new TreeSet<>();
            cuts.add(a);
            cuts.add(b);
            for (TermChange r : rates) {
                if (r.effectiveDate().isAfter(a) && r.effectiveDate().isBefore(b)) {
                    cuts.add(r.effectiveDate());
                }
            }
            if (!before) {
                for (int j = ev; j < events.size() && events.get(j).date().isBefore(b); j++) {
                    cuts.add(events.get(j).date());
                }
            }
            boolean accrueHere = !before && today != null && !today.isBefore(a) && today.isBefore(b);
            if (accrueHere) {
                cuts.add(today);
            }

            BigDecimal sum = BigDecimal.ZERO;
            BigDecimal accruedSum = BigDecimal.ZERO;
            LocalDate s = null;
            for (LocalDate e : cuts) {
                if (s != null) {
                    if (!before) {
                        while (ev < events.size() && !events.get(ev).date().isAfter(s)) {
                            balance = Math.max(0, balance - events.get(ev).amount());
                            ev++;
                        }
                    }
                    long days = ChronoUnit.DAYS.between(s, e);
                    BigDecimal part = BigDecimal.valueOf(balance).multiply(rateAt(rates, s))
                            .multiply(BigDecimal.valueOf(days));
                    sum = sum.add(part);
                    if (accrueHere && e.compareTo(today) <= 0) {
                        accruedSum = accruedSum.add(part);
                    }
                }
                s = e;
            }
            long interest = sum.divide(DAYS_X_PERCENT, 0, RoundingMode.HALF_UP).longValueExact();
            if (accrueHere) {
                accrued = accruedSum.divide(DAYS_X_PERCENT, 0, RoundingMode.HALF_UP).longValueExact();
                accruedDays = (int) ChronoUnit.DAYS.between(a, today);
            }

            long scheduled = principalAt(principals, b, defaultPrincipal);
            long principal = k == n ? balance : Math.min(scheduled, balance);
            long closing = balance - principal;
            out.add(new Installment(k, a, b, (int) ChronoUnit.DAYS.between(a, b), opening, principal, interest,
                    closing, before));
            balance = closing;
            prevDue = b;
            if (!before && closing == 0) {
                break;
            }
        }
        return new LoanSchedule(List.copyOf(out), accrued, accruedDays);
    }

    /** Các thay đổi cùng loại, xếp theo ngày hiệu lực. */
    private static List<TermChange> sorted(List<TermChange> changes, LoanTermChangeKind kind) {
        if (changes == null) {
            return List.of();
        }
        // Sắp ổn định theo ngày hiệu lực: cùng ngày giữ thứ tự đầu vào (thời điểm tạo), dòng sau thắng.
        return changes.stream().filter(c -> c.kind() == kind)
                .sorted(Comparator.comparing(TermChange::effectiveDate)).toList();
    }

    /** Lãi suất áp dụng tại một ngày. */
    private static BigDecimal rateAt(List<TermChange> rates, LocalDate d) {
        BigDecimal rate = null;
        for (TermChange r : rates) {
            if (r.effectiveDate().isAfter(d)) {
                break;
            }
            rate = r.value();
        }
        if (rate == null) {
            rate = rates.isEmpty() ? BigDecimal.ZERO : rates.get(0).value();
        }
        return rate;
    }

    /** Gốc mỗi kỳ áp dụng tại một ngày, không có thì dùng giá trị mặc định. */
    private static long principalAt(List<TermChange> principals, LocalDate d, long fallback) {
        BigDecimal value = null;
        for (TermChange p : principals) {
            if (p.effectiveDate().isAfter(d)) {
                break;
            }
            value = p.value();
        }
        return value != null ? value.longValue() : fallback;
    }
}
