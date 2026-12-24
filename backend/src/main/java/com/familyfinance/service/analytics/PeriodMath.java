package com.familyfinance.service.analytics;

import com.familyfinance.common.BusinessException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Khoảng thời gian, gộp kỳ và dịch kỳ so sánh cho analytics (research R10–R11). Lớp thuần, không truy cập DB.
 */
public final class PeriodMath {

    public static final int MAX_MONTHS_MONTHLY = 36;
    public static final int MAX_MONTHS_COARSE = 120;

    public static final String MONTH = "MONTH";
    public static final String QUARTER = "QUARTER";
    public static final String YEAR = "YEAR";
    public static final String DAY = "DAY";

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private PeriodMath() {
    }

    /** Khoảng tháng [from, to] (cả hai đầu). */
    public record Range(YearMonth from, YearMonth to) {

        public int length() {
            return (int) (to.getYear() * 12L + to.getMonthValue() - (from.getYear() * 12L + from.getMonthValue())) + 1;
        }

        public List<String> months() {
            List<String> out = new ArrayList<>();
            for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
                out.add(m.toString());
            }
            return out;
        }

        public String fromKey() {
            return from.toString();
        }

        public String toKey() {
            return to.toString();
        }
    }

    /**
     * Kiểm tra và dựng khoảng của một truy vấn.
     * DAY: cần đúng một month. Khác: from/to; thiếu thì mặc định 12 tháng gần nhất kết thúc ở thisMonth.
     */
    public static Range resolve(String granularity, String from, String to, String month, YearMonth thisMonth) {
        String g = granularity == null ? MONTH : granularity;
        if (DAY.equals(g)) {
            if (month == null || month.isBlank()) {
                throw invalid("Độ chi tiết theo ngày cần đúng một tháng (month)");
            }
            YearMonth m = parse(month);
            return new Range(m, m);
        }
        YearMonth t = to == null || to.isBlank() ? thisMonth : parse(to);
        YearMonth f = from == null || from.isBlank() ? t.minusMonths(11) : parse(from);
        if (f.isAfter(t)) {
            throw invalid("Tháng bắt đầu không được sau tháng kết thúc");
        }
        Range r = new Range(f, t);
        int max = MONTH.equals(g) ? MAX_MONTHS_MONTHLY : MAX_MONTHS_COARSE;
        if (r.length() > max) {
            throw invalid(MONTH.equals(g)
                    ? "Khoảng theo tháng tối đa " + MAX_MONTHS_MONTHLY + " tháng"
                    : "Khoảng theo quý / năm tối đa " + (MAX_MONTHS_COARSE / 12) + " năm");
        }
        return r;
    }

    /** Khóa kỳ của một tháng theo độ chi tiết: 2026-05 | 2026-Q2 | 2026. */
    public static String bucket(String month, String granularity) {
        if (granularity == null || MONTH.equals(granularity) || DAY.equals(granularity)) {
            return month;
        }
        YearMonth m = parse(month);
        if (QUARTER.equals(granularity)) {
            return m.getYear() + "-Q" + ((m.getMonthValue() - 1) / 3 + 1);
        }
        return String.valueOf(m.getYear());
    }

    /** Danh sách kỳ (đã gộp) theo thứ tự thời gian. DAY: mọi ngày của tháng. */
    public static List<String> periods(Range r, String granularity) {
        if (DAY.equals(granularity)) {
            List<String> days = new ArrayList<>();
            LocalDate d = r.from().atDay(1);
            LocalDate end = r.from().atEndOfMonth();
            for (; !d.isAfter(end); d = d.plusDays(1)) {
                days.add(d.toString());
            }
            return days;
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String m : r.months()) {
            out.add(bucket(m, granularity));
        }
        return new ArrayList<>(out);
    }

    /** Khoảng so sánh: PREVIOUS = liền trước, cùng độ dài; YOY = lùi 12 tháng. */
    public static Range shift(Range r, String compare) {
        if ("YOY".equals(compare)) {
            return new Range(r.from().minusMonths(12), r.to().minusMonths(12));
        }
        int n = r.length();
        return new Range(r.from().minusMonths(n), r.to().minusMonths(n));
    }

    /** Đọc tháng YYYY-MM, sai thì báo lỗi khoảng thời gian. */
    public static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException | NullPointerException e) {
            throw invalid("Tháng không hợp lệ: " + month);
        }
    }

    /** Lỗi khoảng thời gian không hợp lệ. */
    private static BusinessException invalid(String message) {
        return new BusinessException("ANALYTICS_RANGE_INVALID", message);
    }
}
