package com.familyfinance.dashboard;

import com.familyfinance.service.dashboard.ConfigDiffSummarizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 008 T074: tóm tắt thay đổi cấu hình bằng tiếng Việt cho lịch sử (FR-032). JUnit thuần. */
class ConfigDiffSummarizerTest {

    private final ObjectMapper om = new ObjectMapper();
    private final ConfigDiffSummarizer summarizer = new ConfigDiffSummarizer();

    private ObjectNode base() {
        ObjectNode c = om.createObjectNode();
        c.put("schemaVersion", 1);
        c.put("palette", "default");
        ArrayNode pages = c.putArray("pages");
        ObjectNode p = pages.addObject();
        p.put("id", "p_overview");
        p.put("name", "Tổng quan");
        ArrayNode ws = p.putArray("widgets");
        ObjectNode w = ws.addObject();
        w.put("id", "w_1");
        w.putObject("chart").put("kind", "catalog").put("key", "expense_by_owner");
        w.put("w", 6);
        w.put("h", "M");
        w.putObject("settings").put("title", "Tiền ra").put("visual", "bar");
        ObjectNode loans = pages.addObject();
        loans.put("id", "p_loans");
        loans.put("name", "Khoản vay");
        loans.putArray("widgets");
        c.putArray("customCharts");
        return c;
    }

    @Test
    void describesAddedRemovedAndVisualChanges() {
        ObjectNode before = base();
        ObjectNode after = base();
        ((ArrayNode) after.get("pages")).remove(1);
        ArrayNode ws = (ArrayNode) after.get("pages").get(0).get("widgets");
        ((ObjectNode) ws.get(0).get("settings")).put("visual", "line");
        for (int i = 2; i <= 3; i++) {
            ObjectNode w = ws.addObject();
            w.put("id", "w_" + i);
            w.putObject("chart").put("kind", "catalog").put("key", "cashflow_monthly");
            w.put("w", 12);
            w.put("h", "M");
        }
        ((ArrayNode) after.get("customCharts")).addObject().put("id", "c_1");

        String s = summarizer.summarize(before, after);
        assertThat(s).contains("Thêm 2 biểu đồ")
                .contains("Xóa trang Khoản vay")
                .contains("Đổi kiểu 'Tiền ra' sang đường")
                .contains("Sửa thư viện của gia đình")
                .contains(" · ");
    }

    @Test
    void noChangeAndFirstSave() {
        assertThat(summarizer.summarize(base(), base())).isEqualTo(ConfigDiffSummarizer.NO_CHANGE);
        assertThat(summarizer.summarize(null, base())).isEqualTo("Lưu cấu hình đầu tiên");
    }

    @Test
    void layoutAndRenameAreReported() {
        ObjectNode after = base();
        ((ObjectNode) after.get("pages").get(0).get("widgets").get(0)).put("w", 12);
        ((ObjectNode) after.get("pages").get(1)).put("name", "Nợ");
        String s = summarizer.summarize(base(), after);
        assertThat(s).contains("Sắp xếp lại bố cục").contains("Đổi tên trang Khoản vay thành Nợ");
    }

    @Test
    void insertingAWidgetIsNotAReorder() {
        ObjectNode after = base();
        ArrayNode ws = (ArrayNode) after.get("pages").get(0).get("widgets");
        ObjectNode w = ws.insertObject(0);
        w.put("id", "w_new");
        w.putObject("chart").put("kind", "catalog").put("key", "note");
        w.put("w", 12);
        w.put("h", "S");
        assertThat(summarizer.summarize(base(), after)).isEqualTo("Thêm 1 biểu đồ");
    }
}
