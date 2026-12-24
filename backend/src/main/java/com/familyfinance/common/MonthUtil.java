package com.familyfinance.common;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** Tiện ích xử lý tháng dạng YYYY-MM. */
public class MonthUtil {

    /** Danh sách tháng liên tiếp từ from đến to, gồm cả hai đầu. */
    public static List<String> range(String from, String to) {
        YearMonth start = YearMonth.parse(from);
        YearMonth end = YearMonth.parse(to);

        List<String> result = new ArrayList<>();
        while (!start.isAfter(end)) {
            result.add(start.toString());
            start = start.plusMonths(1);
        }
        return result;
    }
}
