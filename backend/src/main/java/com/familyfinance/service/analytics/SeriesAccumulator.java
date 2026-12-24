package com.familyfinance.service.analytics;

import com.familyfinance.dto.analytics.SeriesDTO;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Gom giá trị theo (nhóm, kỳ). FLOW: cộng dồn trong kỳ. BALANCE: giữ giá trị của tháng muộn nhất trong kỳ
 * (số dư cuối kỳ). Kỳ không có giá trị: FLOW = 0, BALANCE = null.
 */
final class SeriesAccumulator {

    private final List<String> periods;
    private final Map<String, Integer> index = new HashMap<>();
    private final boolean balance;
    private final Map<String, Number[]> values = new LinkedHashMap<>();
    /** BALANCE: tháng đã ghi cho mỗi (nhóm, kỳ) để giữ tháng muộn nhất. */
    private final Map<String, String[]> balanceMonth = new HashMap<>();

    /** Chuẩn bị cho các kỳ đã cho; chỉ số số dư để trống kỳ thiếu, dòng tiền ghi 0. */
    SeriesAccumulator(List<String> periods, boolean balance) {
        this.periods = periods;
        this.balance = balance;
        for (int i = 0; i < periods.size(); i++) {
            index.put(periods.get(i), i);
        }
    }

    /** Đảm bảo nhóm có mặt (kể cả khi toàn 0). */
    void touch(String group) {
        values.computeIfAbsent(key(group), g -> newRow());
    }

    /** Cộng một số tiền vào nhóm và kỳ; kỳ ngoài khoảng bị bỏ qua. */
    void add(String group, String period, long amount) {
        Integer i = index.get(period);
        if (i == null) {
            return;
        }
        Number[] row = values.computeIfAbsent(key(group), g -> newRow());
        long cur = row[i] == null ? 0 : row[i].longValue();
        row[i] = cur + amount;
    }

    /** BALANCE: số dư của nhóm tại tháng month (thuộc kỳ period); cộng nếu cùng tháng (nhiều tài khoản trong nhóm). */
    void setBalance(String group, String period, String month, long amount) {
        Integer i = index.get(period);
        if (i == null) {
            return;
        }
        String k = key(group);
        Number[] row = values.computeIfAbsent(k, g -> newRow());
        String[] months = balanceMonth.computeIfAbsent(k, g -> new String[periods.size()]);
        if (months[i] == null || month.compareTo(months[i]) > 0) {
            months[i] = month;
            row[i] = amount;
        } else if (month.equals(months[i])) {
            row[i] = (row[i] == null ? 0 : row[i].longValue()) + amount;
        }
    }

    /** Chưa có số liệu nào. */
    boolean isEmpty() {
        return values.isEmpty();
    }

    /** Đổi thành các chuỗi trả về cho giao diện. */
    List<SeriesDTO> toSeries(String metric, String defaultLabel, Function<String, String> labelOf) {
        List<SeriesDTO> out = new ArrayList<>();
        for (Map.Entry<String, Number[]> e : values.entrySet()) {
            String group = e.getKey().isEmpty() ? null : e.getKey();
            String label = group == null ? defaultLabel : labelOf.apply(group);
            out.add(new SeriesDTO(metric, group, label, toList(e.getValue())));
        }
        out.sort(Comparator.comparing(s -> s.getLabel() == null ? "" : s.getLabel(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** Một chuỗi duy nhất (không nhóm); luôn có kể cả khi không có dữ liệu. */
    SeriesDTO single(String metric, String label) {
        Number[] row = values.getOrDefault("", newRow());
        return new SeriesDTO(metric, null, label, toList(row));
    }

    /** Giá trị theo kỳ của một nhóm. */
    Number[] rowOf(String group) {
        return values.getOrDefault(key(group), newRow());
    }

    /** Mảng sang danh sách, giữ null. */
    private List<Number> toList(Number[] row) {
        List<Number> l = new ArrayList<>(row.length);
        for (Number n : row) {
            l.add(n);
        }
        return l;
    }

    /** Dòng trống: 0 với dòng tiền, null với số dư. */
    private Number[] newRow() {
        Number[] row = new Number[periods.size()];
        if (!balance) {
            for (int i = 0; i < row.length; i++) {
                row[i] = 0L;
            }
        }
        return row;
    }

    /** Khóa nhóm, null thành chuỗi rỗng. */
    private static String key(String group) {
        return group == null ? "" : group;
    }
}
