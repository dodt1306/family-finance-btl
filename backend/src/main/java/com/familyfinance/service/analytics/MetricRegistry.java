package com.familyfinance.service.analytics;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.analytics.AnalyticsFilters;
import com.familyfinance.dto.analytics.AnalyticsQuery;
import com.familyfinance.dto.analytics.DimensionInfo;
import com.familyfinance.dto.analytics.MetricInfo;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Danh sách chỉ số, chiều nhóm và ma trận hợp lệ (data-model §4–5). Biểu đồ có sẵn và biểu đồ tự tạo
 * dùng chung danh sách này (research R3).
 */
@Component
public class MetricRegistry {

    /** Loại chỉ số: dòng tiền, số dư, tức thời, lịch tương lai. */
    public enum Kind { FLOW, BALANCE, SNAPSHOT, SCHEDULE }

    /** Một chỉ số. dayCapable: dùng được với độ chi tiết DAY (lịch nhiệt). */
    public record Metric(String key, String label, Kind kind, String unit, List<String> dimensions,
                         List<String> filters, boolean dayCapable) {
        public boolean supportsDimension(String d) {
            return dimensions.contains(d);
        }

        public boolean supportsFilter(String f) {
            return filters.contains(f)
                    || ("include_closed".equals(f) && (kind == Kind.BALANCE || kind == Kind.SNAPSHOT));
        }
    }

    public static final Map<String, String> DIMENSIONS = new LinkedHashMap<>();

    static {
        DIMENSIONS.put("time", "Thời gian");
        DIMENSIONS.put("none", "Không nhóm");
        DIMENSIONS.put("owner", "Người chi");
        DIMENSIONS.put("expense_group", "Nhóm tiền ra");
        DIMENSIONS.put("fund", "Quỹ");
        DIMENSIONS.put("fund_type", "Loại quỹ");
        DIMENSIONS.put("account", "Tài khoản");
        DIMENSIONS.put("account_type", "Loại tài khoản");
        DIMENSIONS.put("bank", "Ngân hàng");
        DIMENSIONS.put("term", "Kỳ hạn");
        DIMENSIONS.put("rate_band", "Mức lãi suất");
        DIMENSIONS.put("liability", "Khoản vay");
        DIMENSIONS.put("recurring_item", "Khoản cố định");
    }

    private final Map<String, Metric> metrics = new LinkedHashMap<>();

    /** Khai báo toàn bộ chỉ số cùng cách nhóm và bộ lọc được phép. */
    public MetricRegistry() {
        List<String> expDims = List.of("time", "owner", "expense_group", "fund", "recurring_item");
        List<String> expFilters = List.of("owner", "expense_group", "fund");
        List<String> allocDims = List.of("time", "fund", "account");
        List<String> allocFilters = List.of("owner", "fund", "account");

        flow("income", "Tiền vào", List.of("time", "account", "owner"), List.of("owner", "account"), true);
        flow("expense", "Tiền ra", expDims, expFilters, true);
        flow("expense_fixed", "Tiền ra cố định", expDims, expFilters, true);
        flow("expense_manual", "Tiền ra phát sinh", expDims, expFilters, true);
        flow("debt_payment", "Trả nợ", expDims, expFilters, true);
        flow("advance_repay", "Trả tạm ứng", expDims, expFilters, true);
        flow("allocation", "Tích lũy", allocDims, allocFilters, true);
        flow("withdrawal", "Rút từ tiết kiệm / quỹ", allocDims, allocFilters, true);
        flow("net_allocation", "Tích lũy ròng", allocDims, allocFilters, true);
        flow("remaining", "Còn lại", List.of("time"), List.of("owner"), true);
        flow("remaining_after_credit", "Còn lại sau mua trả sau", List.of("time"), List.of("owner"), false);
        put(new Metric("allocation_rate", "Tỷ lệ tích lũy (%)", Kind.FLOW, "PERCENT", List.of("time"),
                List.of("owner"), false));
        put(new Metric("keep_rate", "Tỷ lệ giữ lại (%)", Kind.FLOW, "PERCENT", List.of("time"),
                List.of("owner"), false));
        flow("loan_interest", "Lãi vay đã trả", List.of("time"), List.of(), false);
        flow("account_flow_in", "Tiền vào tài khoản", List.of("time", "account", "account_type"),
                List.of("account", "account_type"), false);
        flow("account_flow_out", "Tiền ra khỏi tài khoản", List.of("time", "account", "account_type"),
                List.of("account", "account_type"), false);

        balance("account_balance", "Số dư tài khoản", List.of("time", "account", "account_type"),
                List.of("account", "account_type"));
        balance("savings_total", "Tổng tiết kiệm", List.of("time", "account"), List.of("account"));
        balance("balance_total", "Tổng số dư", List.of("time"), List.of());
        balance("total_assets", "Tổng tài sản", List.of("time"), List.of());
        balance("total_advance", "Tổng tạm ứng", List.of("time"), List.of());
        balance("net_worth", "Tài sản ròng", List.of("time"), List.of());
        balance("fund_balance", "Số dư quỹ", List.of("time", "fund", "fund_type", "account"),
                List.of("fund", "fund_type", "account"));
        balance("fund_total", "Tổng quỹ", List.of("time", "account"), List.of("account"));
        balance("fund_unallocated", "Phần chưa phân bổ", List.of("time", "account"), List.of("account"));
        balance("debt_remaining", "Dư nợ", List.of("time", "liability"), List.of("liability"));

        snapshot("current_balance", "Số dư hiện tại", "VND", List.of("none", "account", "account_type"),
                List.of("account", "account_type"));
        snapshot("savings_detail", "Sổ tiết kiệm", "VND", List.of("none", "account", "bank", "term", "rate_band"),
                List.of("account"));
        snapshot("fund_current", "Quỹ hiện tại", "VND", List.of("none", "fund", "fund_type", "account"),
                List.of("fund", "fund_type", "account"));
        snapshot("debt_current", "Khoản vay hiện tại", "VND", List.of("none", "liability"), List.of("liability"));
        snapshot("savings_due_soon_count", "Số sổ sắp đáo hạn", "COUNT", List.of("none"), List.of());
        snapshot("fund_negative_count", "Số quỹ âm", "COUNT", List.of("none"), List.of());

        put(new Metric("maturity_schedule", "Đáo hạn theo tháng", Kind.SCHEDULE, "VND",
                List.of("time", "account"), List.of("account"), false));
        put(new Metric("expected_interest", "Lãi dự kiến", Kind.SCHEDULE, "VND",
                List.of("time", "account"), List.of("account"), false));
        put(new Metric("repayment_schedule", "Lịch trả gốc / lãi", Kind.SCHEDULE, "VND",
                List.of("time", "liability"), List.of("liability"), false));
    }

    /** Đăng ký chỉ số dòng tiền. */
    private void flow(String key, String label, List<String> dims, List<String> filters, boolean dayCapable) {
        put(new Metric(key, label, Kind.FLOW, "VND", dims, filters, dayCapable));
    }

    /** Đăng ký chỉ số số dư. */
    private void balance(String key, String label, List<String> dims, List<String> filters) {
        put(new Metric(key, label, Kind.BALANCE, "VND", dims, filters, false));
    }

    /** Đăng ký chỉ số tức thời. */
    private void snapshot(String key, String label, String unit, List<String> dims, List<String> filters) {
        put(new Metric(key, label, Kind.SNAPSHOT, unit, dims, filters, false));
    }

    /** Thêm chỉ số vào danh mục. */
    private void put(Metric m) {
        metrics.put(m.key(), m);
    }

    /** Chỉ số theo khóa, không có thì báo lỗi. */
    public Metric get(String key) {
        Metric m = metrics.get(key);
        if (m == null) {
            throw new BusinessException("ANALYTICS_UNKNOWN_METRIC", "Chỉ số không hỗ trợ: " + key);
        }
        return m;
    }

    /** Mọi chỉ số. */
    public List<Metric> all() {
        return List.copyOf(metrics.values());
    }

    /** Thông tin chỉ số cho giao diện. */
    public List<MetricInfo> infos() {
        return metrics.values().stream()
                .map(m -> new MetricInfo(m.key(), m.label(), m.kind().name(), m.unit(), m.dimensions(), m.filters()))
                .toList();
    }

    /** Thông tin các cách nhóm cho giao diện. */
    public List<DimensionInfo> dimensionInfos() {
        return DIMENSIONS.entrySet().stream().map(e -> new DimensionInfo(e.getKey(), e.getValue())).toList();
    }

    /**
     * Kiểm tra tổ hợp chỉ số × chiều nhóm × độ chi tiết (data-model §5).
     *
     * @throws BusinessException ANALYTICS_UNKNOWN_METRIC / ANALYTICS_INVALID_COMBINATION
     */
    public List<Metric> validate(AnalyticsQuery q) {
        if (q.getMetrics() == null || q.getMetrics().isEmpty()) {
            throw combination("Cần ít nhất một chỉ số");
        }
        if (q.getMetrics().size() > 3) {
            throw combination("Một biểu đồ tối đa 3 chỉ số");
        }
        String groupBy = q.groupByOrTime();
        if (!DIMENSIONS.containsKey(groupBy)) {
            throw new BusinessException("ANALYTICS_UNKNOWN_METRIC", "Chiều nhóm không hỗ trợ: " + groupBy);
        }
        List<Metric> ms = new ArrayList<>();
        for (String key : q.getMetrics()) {
            ms.add(get(key));
        }
        Set<Kind> kinds = new java.util.HashSet<>();
        for (Metric m : ms) {
            kinds.add(m.kind());
            if (!m.supportsDimension(groupBy)) {
                throw combination("Chỉ số \"" + m.label() + "\" không nhóm được theo \"" + DIMENSIONS.get(groupBy) + "\"");
            }
            if (PeriodMath.DAY.equals(q.granularityOrMonth()) && !m.dayCapable()) {
                throw combination("Chỉ số \"" + m.label() + "\" không có số liệu theo ngày");
            }
        }
        if (kinds.size() > 1) {
            boolean flowBalance = kinds.stream().allMatch(k -> k == Kind.FLOW || k == Kind.BALANCE);
            if (!flowBalance || !"time".equals(groupBy)) {
                throw combination("Các chỉ số này không ghép được vào một biểu đồ");
            }
        }
        return ms;
    }

    /** Bộ lọc có giá trị nhưng không áp dụng được cho ít nhất một chỉ số (FR-024). */
    public List<String> notAppliedFilters(List<Metric> ms, AnalyticsFilters f) {
        List<String> out = new ArrayList<>();
        for (String key : activeFilters(f)) {
            if (ms.stream().anyMatch(m -> !m.supportsFilter(key))) {
                out.add(key);
            }
        }
        return out;
    }

    /** Khóa bộ lọc đang có giá trị, theo tên chiều. */
    public static List<String> activeFilters(AnalyticsFilters f) {
        List<String> keys = new ArrayList<>();
        if (notEmpty(f.getOwner())) keys.add("owner");
        if (notEmpty(f.getAccountIds())) keys.add("account");
        if (notEmpty(f.getAccountTypes())) keys.add("account_type");
        if (notEmpty(f.getFundIds())) keys.add("fund");
        if (notEmpty(f.getFundTypes())) keys.add("fund_type");
        if (notEmpty(f.getExpenseGroups())) keys.add("expense_group");
        if (notEmpty(f.getLiabilityIds())) keys.add("liability");
        if (f.includeClosedOrFalse()) keys.add("include_closed");
        return keys;
    }

    /** Danh sách có phần tử không. */
    private static boolean notEmpty(List<?> l) {
        return l != null && !l.isEmpty();
    }

    /** Lỗi ghép chỉ số / cách nhóm không hợp lệ. */
    private static BusinessException combination(String message) {
        return new BusinessException("ANALYTICS_INVALID_COMBINATION", message);
    }
}
