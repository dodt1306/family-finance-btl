package com.familyfinance.service.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tóm tắt thay đổi giữa hai bản cấu hình dashboard bằng tiếng Việt cho lịch sử (FR-032), ví dụ
 * "Thêm 2 biểu đồ · Xóa trang Khoản vay · Đổi kiểu 'Tiền ra' sang đường".
 */
@Component
public class ConfigDiffSummarizer {

    public static final String NO_CHANGE = "Không thay đổi nội dung";

    private static final Map<String, String> VISUALS = Map.ofEntries(
            Map.entry("bar", "cột"), Map.entry("stacked-bar", "cột chồng"), Map.entry("hbar", "cột ngang"),
            Map.entry("line", "đường"), Map.entry("area", "miền"), Map.entry("stacked-area", "miền chồng"),
            Map.entry("pie", "tròn"), Map.entry("donut", "vành khuyên"), Map.entry("waterfall", "thác nước"),
            Map.entry("heatmap", "lịch nhiệt"), Map.entry("table", "bảng"), Map.entry("kpi", "thẻ số"));

    /** Ô biểu đồ và trang chứa nó. */
    private record Widget(String pageName, JsonNode node) {
    }

    /** Mô tả ngắn thay đổi giữa hai bản cấu hình. */
    public String summarize(JsonNode before, JsonNode after) {
        if (before == null || before.isNull()) {
            return "Lưu cấu hình đầu tiên";
        }
        if (after == null || Objects.equals(before, after)) {
            return NO_CHANGE;
        }
        List<String> parts = new ArrayList<>();

        Map<String, String> pagesBefore = pageNames(before);
        Map<String, String> pagesAfter = pageNames(after);
        for (var e : pagesAfter.entrySet()) {
            if (!pagesBefore.containsKey(e.getKey())) parts.add("Thêm trang " + e.getValue());
            else if (!pagesBefore.get(e.getKey()).equals(e.getValue())) {
                parts.add("Đổi tên trang " + pagesBefore.get(e.getKey()) + " thành " + e.getValue());
            }
        }
        for (var e : pagesBefore.entrySet()) {
            if (!pagesAfter.containsKey(e.getKey())) parts.add("Xóa trang " + e.getValue());
        }
        if (!new ArrayList<>(pagesBefore.keySet()).equals(new ArrayList<>(pagesAfter.keySet()))
                && pagesBefore.keySet().containsAll(pagesAfter.keySet())
                && pagesAfter.keySet().containsAll(pagesBefore.keySet())) {
            parts.add("Sắp xếp lại các trang");
        }

        Map<String, Widget> wb = widgets(before);
        Map<String, Widget> wa = widgets(after);
        int added = 0;
        int removed = 0;
        int changedSettings = 0;
        boolean layout = false;
        for (var e : wa.entrySet()) {
            Widget old = wb.get(e.getKey());
            if (old == null) {
                added++;
                continue;
            }
            JsonNode n = e.getValue().node();
            JsonNode o = old.node();
            String vOld = o.path("settings").path("visual").asText("");
            String vNew = n.path("settings").path("visual").asText("");
            if (!vOld.equals(vNew) && !vNew.isEmpty()) {
                parts.add("Đổi kiểu '" + title(n) + "' sang " + VISUALS.getOrDefault(vNew, vNew));
            } else if (!Objects.equals(o.get("settings"), n.get("settings")) || !Objects.equals(o.get("chart"), n.get("chart"))) {
                changedSettings++;
            }
            if (!Objects.equals(o.get("w"), n.get("w")) || !Objects.equals(o.get("h"), n.get("h"))
                    || !Objects.equals(o.get("collapsed"), n.get("collapsed"))
                    || !old.pageName().equals(e.getValue().pageName())) {
                layout = true;
            }
        }
        // Đổi thứ tự: so thứ tự tương đối của các ô có ở cả hai bản (chèn / xóa ô không tính là sắp xếp lại).
        if (!layout) {
            List<String> orderBefore = wb.keySet().stream().filter(wa::containsKey).toList();
            List<String> orderAfter = wa.keySet().stream().filter(wb::containsKey).toList();
            layout = !orderBefore.equals(orderAfter);
        }
        for (String id : wb.keySet()) {
            if (!wa.containsKey(id)) removed++;
        }
        if (added > 0) parts.add("Thêm " + added + " biểu đồ");
        if (removed > 0) parts.add("Xóa " + removed + " biểu đồ");
        if (changedSettings > 0) parts.add("Sửa thiết lập " + changedSettings + " biểu đồ");
        if (layout) parts.add("Sắp xếp lại bố cục");

        if (!Objects.equals(before.get("customCharts"), after.get("customCharts"))) {
            parts.add("Sửa thư viện của gia đình");
        }
        if (!Objects.equals(before.get("palette"), after.get("palette"))) {
            parts.add("Đổi bảng màu");
        }
        if (!Objects.equals(before.get("defaultPageId"), after.get("defaultPageId"))) {
            String name = pagesAfter.get(after.path("defaultPageId").asText());
            parts.add("Đặt trang mặc định" + (name != null ? " là " + name : ""));
        }
        return parts.isEmpty() ? NO_CHANGE : String.join(" · ", parts);
    }

    /** Tên trang theo mã. */
    private static Map<String, String> pageNames(JsonNode c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (JsonNode p : c.path("pages")) {
            m.put(p.path("id").asText(), p.path("name").asText());
        }
        return m;
    }

    /** Ô biểu đồ theo mã. */
    private static Map<String, Widget> widgets(JsonNode c) {
        Map<String, Widget> m = new LinkedHashMap<>();
        for (JsonNode p : c.path("pages")) {
            for (JsonNode w : p.path("widgets")) {
                m.put(w.path("id").asText(), new Widget(p.path("id").asText(), w));
            }
        }
        return m;
    }

    /** Tên hiển thị của ô. */
    private static String title(JsonNode w) {
        String t = w.path("settings").path("title").asText("");
        if (!t.isBlank()) return t;
        String key = w.path("chart").path("key").asText("");
        return key.isBlank() ? "Biểu đồ tự tạo" : key;
    }
}
