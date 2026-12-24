package com.familyfinance.service.dashboard;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.analytics.AnalyticsQuery;
import com.familyfinance.service.analytics.MetricRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Kiểm tra cấu trúc và giới hạn của tài liệu cấu hình dashboard (contracts/dashboard-config.md, schemaVersion 1).
 * Ý nghĩa hiển thị (khóa biểu đồ thư viện, kiểu hiển thị) do frontend chịu trách nhiệm.
 */
@Component
@RequiredArgsConstructor
public class DashboardConfigValidator {

    public static final int MAX_BYTES = 262_144;
    public static final int MAX_PAGES = 10;
    public static final int MAX_WIDGETS_PER_PAGE = 40;
    public static final int MAX_CUSTOM_CHARTS = 50;

    private static final Pattern PAGE_ID = Pattern.compile("[a-z0-9_]{1,40}");
    private static final Pattern ITEM_ID = Pattern.compile("[A-Za-z0-9_\\-]{1,60}");
    private static final Set<String> PALETTES = Set.of("default", "high-contrast");
    private static final Set<Integer> WIDTHS = Set.of(3, 4, 6, 8, 9, 12);
    private static final Set<String> HEIGHTS = Set.of("S", "M", "L");

    private final MetricRegistry registry;

    /** Kiểm tra toàn bộ cấu hình trước khi lưu: kích thước, trang, ô. */
    public void validate(JsonNode content) {
        if (content == null || !content.isObject()) {
            throw invalid("content", "phải là một đối tượng JSON");
        }
        if (content.toString().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw invalid("content", "vượt quá 256 KB");
        }
        if (!content.path("schemaVersion").isInt() || content.path("schemaVersion").asInt() != 1) {
            throw invalid("schemaVersion", "phải là 1");
        }
        JsonNode palette = content.get("palette");
        if (palette != null && !palette.isNull() && !PALETTES.contains(palette.asText())) {
            throw invalid("palette", "không hợp lệ");
        }

        JsonNode pages = content.get("pages");
        if (pages == null || !pages.isArray() || pages.isEmpty()) {
            throw invalid("pages", "cần ít nhất một trang");
        }
        if (pages.size() > MAX_PAGES) {
            throw invalid("pages", "tối đa " + MAX_PAGES + " trang");
        }
        Set<String> pageIds = new HashSet<>();
        Set<String> widgetIds = new HashSet<>();
        for (int p = 0; p < pages.size(); p++) {
            JsonNode page = pages.get(p);
            String at = "pages[" + p + "]";
            String id = page.path("id").asText("");
            if (!PAGE_ID.matcher(id).matches()) throw invalid(at + ".id", "không hợp lệ");
            if (!pageIds.add(id)) throw invalid(at + ".id", "bị trùng");
            textLength(page.get("name"), at + ".name", 1, 40, true);
            JsonNode widgets = page.get("widgets");
            if (widgets == null || widgets.isNull()) continue;
            if (!widgets.isArray()) throw invalid(at + ".widgets", "phải là danh sách");
            if (widgets.size() > MAX_WIDGETS_PER_PAGE) {
                throw invalid(at + ".widgets", "tối đa " + MAX_WIDGETS_PER_PAGE + " ô mỗi trang");
            }
            for (int w = 0; w < widgets.size(); w++) {
                validateWidget(widgets.get(w), at + ".widgets[" + w + "]", widgetIds);
            }
        }
        JsonNode def = content.get("defaultPageId");
        if (def != null && !def.isNull() && !pageIds.contains(def.asText())) {
            throw invalid("defaultPageId", "không trỏ tới trang nào");
        }

        JsonNode custom = content.get("customCharts");
        if (custom != null && !custom.isNull()) {
            if (!custom.isArray()) throw invalid("customCharts", "phải là danh sách");
            if (custom.size() > MAX_CUSTOM_CHARTS) {
                throw invalid("customCharts", "tối đa " + MAX_CUSTOM_CHARTS + " biểu đồ tự tạo");
            }
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < custom.size(); i++) {
                JsonNode c = custom.get(i);
                String at = "customCharts[" + i + "]";
                String id = c.path("id").asText("");
                if (!ITEM_ID.matcher(id).matches()) throw invalid(at + ".id", "không hợp lệ");
                if (!ids.add(id)) throw invalid(at + ".id", "bị trùng");
                textLength(c.get("name"), at + ".name", 1, 80, true);
                textLength(c.get("description"), at + ".description", 0, 300, false);
                validateDefinition(c.get("definition"), at + ".definition");
            }
        }
    }

    /** Kiểm tra một ô: mã, kích thước, biểu đồ. */
    private void validateWidget(JsonNode w, String at, Set<String> widgetIds) {
        String id = w.path("id").asText("");
        if (!ITEM_ID.matcher(id).matches()) throw invalid(at + ".id", "không hợp lệ");
        if (!widgetIds.add(id)) throw invalid(at + ".id", "bị trùng");
        if (!w.path("w").isInt() || !WIDTHS.contains(w.path("w").asInt())) {
            throw invalid(at + ".w", "phải là 3, 4, 6, 8, 9 hoặc 12");
        }
        if (!HEIGHTS.contains(w.path("h").asText(""))) throw invalid(at + ".h", "phải là S, M hoặc L");
        JsonNode chart = w.get("chart");
        if (chart == null || !chart.isObject()) throw invalid(at + ".chart", "bắt buộc");
        String kind = chart.path("kind").asText("");
        if ("catalog".equals(kind)) {
            textLength(chart.get("key"), at + ".chart.key", 1, 60, true);
        } else if ("custom".equals(kind)) {
            validateDefinition(chart.get("definition"), at + ".chart.definition");
        } else {
            throw invalid(at + ".chart.kind", "phải là catalog hoặc custom");
        }
        JsonNode s = w.get("settings");
        if (s != null && !s.isNull()) {
            if (!s.isObject()) throw invalid(at + ".settings", "phải là đối tượng");
            textLength(s.get("title"), at + ".settings.title", 0, 80, false);
            textLength(s.get("note"), at + ".settings.note", 0, 2000, false);
            JsonNode refs = s.get("referenceLines");
            if (refs != null && refs.isArray() && refs.size() > 3) {
                throw invalid(at + ".settings.referenceLines", "tối đa 3 đường");
            }
            JsonNode topN = s.get("topN");
            if (topN != null && !topN.isNull() && (!topN.isInt() || topN.asInt() < 3 || topN.asInt() > 20)) {
                throw invalid(at + ".settings.topN", "phải từ 3 đến 20");
            }
        }
    }

    /** Kiểm tra định nghĩa biểu đồ tự tạo. */
    private void validateDefinition(JsonNode d, String at) {
        if (d == null || !d.isObject()) throw invalid(at, "bắt buộc");
        JsonNode metrics = d.get("metrics");
        if (metrics == null || !metrics.isArray() || metrics.isEmpty() || metrics.size() > 3) {
            throw invalid(at + ".metrics", "cần 1 đến 3 chỉ số");
        }
        List<String> keys = new ArrayList<>();
        metrics.forEach(m -> keys.add(m.asText()));
        AnalyticsQuery q = new AnalyticsQuery();
        q.setId("validate");
        q.setMetrics(keys);
        q.setGroupBy(d.path("groupBy").asText("time"));
        try {
            registry.validate(q);
        } catch (BusinessException e) {
            throw invalid(at, e.getMessage());
        }
    }

    /** Kiểm tra độ dài một trường chữ. */
    private static void textLength(JsonNode n, String at, int min, int max, boolean required) {
        if (n == null || n.isNull()) {
            if (required) throw invalid(at, "bắt buộc");
            return;
        }
        if (!n.isTextual()) throw invalid(at, "phải là chuỗi");
        int len = n.asText().trim().length();
        if (len < min || n.asText().length() > max) {
            throw invalid(at, "độ dài phải từ " + min + " đến " + max + " ký tự");
        }
    }

    /** Lỗi cấu hình kèm vị trí sai. */
    private static BusinessException invalid(String field, String message) {
        return new BusinessException("DASHBOARD_CONFIG_INVALID", field + ": " + message);
    }
}
