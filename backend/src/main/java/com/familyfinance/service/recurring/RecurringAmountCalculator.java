package com.familyfinance.service.recurring;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.enumtype.RecurringPatternType;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Số tiền của mục cố định theo tháng (spec 005 FR-004..FR-007). Lớp thuần: không Spring, không DB.
 * CYCLIC: tháng M dùng phần tử thứ ((số tháng từ start tới M) mod N) + 1.
 */
public final class RecurringAmountCalculator {

    public static final int MIN_CYCLE = 2;
    public static final int MAX_CYCLE = 12;
    public static final int MAX_PREVIEW = 24;

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private RecurringAmountCalculator() {
    }

    /** Số tiền của tháng; rỗng khi tháng trước tháng bắt đầu hoặc mẫu không hợp lệ. */
    public static Optional<Long> amountFor(AmountPattern p, YearMonth month) {
        if (!isValid(p) || month.isBefore(p.start())) {
            return Optional.empty();
        }
        if (p.type() == RecurringPatternType.FIXED) {
            return Optional.of(p.fixedAmount());
        }
        return Optional.of(p.cycleAmounts().get(cycleIndex(p, month) - 1));
    }

    /** Vị trí 1..N trong chu kỳ (FIXED luôn 1). */
    public static int cycleIndex(AmountPattern p, YearMonth month) {
        if (p.type() != RecurringPatternType.CYCLIC || p.cycleAmounts().isEmpty()) {
            return 1;
        }
        long offset = ChronoUnit.MONTHS.between(p.start(), month);
        int n = p.cycleAmounts().size();
        return (int) Math.floorMod(offset, n) + 1;
    }

    /** Xem trước {@code months} tháng bắt đầu từ {@code from}; bỏ qua tháng không có số tiền. */
    public static List<PreviewRow> preview(AmountPattern p, YearMonth from, int months) {
        validate(p);
        int n = Math.max(1, Math.min(months, MAX_PREVIEW));
        List<PreviewRow> rows = new ArrayList<>(n);
        YearMonth m = from;
        for (int i = 0; i < n; i++, m = m.plusMonths(1)) {
            YearMonth month = m;
            amountFor(p, month).ifPresent(a -> rows.add(new PreviewRow(month.toString(), a, cycleIndex(p, month))));
        }
        return rows;
    }

    /** Mẫu lặp có hợp lệ không, không ném lỗi. */
    public static boolean isValid(AmountPattern p) {
        try {
            validate(p);
            return true;
        } catch (BusinessException e) {
            return false;
        }
    }

    /** Ném RECURRING_INVALID_PATTERN, chỉ rõ dòng lỗi (1-based) nếu có. */
    public static void validate(AmountPattern p) {
        if (p == null || p.type() == null) {
            throw invalid("Chưa chọn kiểu số tiền");
        }
        if (p.start() == null) {
            throw invalid("Chưa chọn tháng bắt đầu");
        }
        if (p.type() == RecurringPatternType.FIXED) {
            if (p.fixedAmount() == null || p.fixedAmount() <= 0) {
                throw invalid("Số tiền cố định phải lớn hơn 0");
            }
            return;
        }
        List<Long> amounts = p.cycleAmounts();
        if (amounts.size() < MIN_CYCLE || amounts.size() > MAX_CYCLE) {
            throw invalid("Chu kỳ phải có từ " + MIN_CYCLE + " đến " + MAX_CYCLE + " tháng (hiện có " + amounts.size() + ")");
        }
        for (int i = 0; i < amounts.size(); i++) {
            Long a = amounts.get(i);
            if (a == null || a <= 0) {
                throw invalid("Số tiền ở dòng " + (i + 1) + " phải lớn hơn 0");
            }
        }
    }

    /** Lỗi mẫu lặp không hợp lệ. */
    private static BusinessException invalid(String message) {
        return new BusinessException("RECURRING_INVALID_PATTERN", message);
    }
}
