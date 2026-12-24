package com.familyfinance.dashboard;

import com.familyfinance.common.BusinessException;
import com.familyfinance.service.analytics.MetricRegistry;
import com.familyfinance.service.dashboard.DashboardConfigValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** 008 T056: cấu trúc và giới hạn của tài liệu cấu hình (contracts/dashboard-config.md). JUnit thuần. */
class DashboardConfigValidatorTest {

    private final ObjectMapper om = new ObjectMapper();
    private final DashboardConfigValidator validator = new DashboardConfigValidator(new MetricRegistry());

    private ObjectNode valid() {
        ObjectNode c = om.createObjectNode();
        c.put("schemaVersion", 1);
        c.put("defaultPageId", "p_a");
        ArrayNode pages = c.putArray("pages");
        ObjectNode p = pages.addObject();
        p.put("id", "p_a");
        p.put("name", "Tổng quan");
        ObjectNode w = p.putArray("widgets").addObject();
        w.put("id", "w_1");
        w.putObject("chart").put("kind", "catalog").put("key", "cashflow_monthly");
        w.put("w", 12);
        w.put("h", "M");
        w.putObject("settings").put("title", "Dòng tiền");
        return c;
    }

    private String error(Consumer<ObjectNode> mutate) {
        ObjectNode c = valid();
        mutate.accept(c);
        try {
            validator.validate(c);
            return null;
        } catch (BusinessException e) {
            assertThat(e.getCode()).isEqualTo("DASHBOARD_CONFIG_INVALID");
            return e.getMessage();
        }
    }

    private static ObjectNode widget(ObjectNode c) {
        return (ObjectNode) c.get("pages").get(0).get("widgets").get(0);
    }

    @Test
    void validDocumentPasses() {
        assertThat(error(c -> { })).isNull();
    }

    @Test
    void rejectsBadStructure() {
        assertThat(error(c -> c.put("schemaVersion", 2))).startsWith("schemaVersion");
        assertThat(error(c -> ((ArrayNode) c.get("pages")).addObject().put("id", "p_a").put("name", "Trùng")))
                .contains("bị trùng");
        assertThat(error(c -> widget(c).put("w", 5))).contains(".w");
        assertThat(error(c -> widget(c).put("h", "XL"))).contains(".h");
        assertThat(error(c -> c.put("defaultPageId", "p_missing"))).startsWith("defaultPageId");
        assertThat(error(c -> ((ObjectNode) c.get("pages").get(0)).put("name", "x".repeat(41)))).contains(".name");
        assertThat(error(c -> ((ObjectNode) widget(c).get("settings")).put("title", "x".repeat(81)))).contains("title");
        assertThat(error(c -> ((ObjectNode) widget(c).get("settings")).put("note", "x".repeat(2001)))).contains("note");
        assertThat(error(c -> ((ObjectNode) widget(c).get("settings")).put("topN", 2))).contains("topN");
        assertThat(error(c -> {
            ArrayNode refs = ((ObjectNode) widget(c).get("settings")).putArray("referenceLines");
            for (int i = 0; i < 4; i++) refs.addObject().put("type", "average");
        })).contains("referenceLines");
        assertThat(error(c -> {
            ObjectNode dup = ((ArrayNode) c.get("pages").get(0).get("widgets")).addObject();
            dup.setAll(widget(c).deepCopy());
        })).contains("bị trùng");
    }

    @Test
    void customDefinitionsUseTheMetricMatrix() {
        assertThat(error(c -> {
            ObjectNode cc = c.putArray("customCharts").addObject();
            cc.put("id", "c_1");
            cc.put("name", "Chi theo quý");
            ObjectNode d = cc.putObject("definition");
            d.put("groupBy", "time");
            d.putArray("metrics").add("expense").add("net_allocation");
        })).isNull();
        assertThat(error(c -> {
            ObjectNode cc = c.putArray("customCharts").addObject();
            cc.put("id", "c_1");
            cc.put("name", "Sai");
            ObjectNode d = cc.putObject("definition");
            d.put("groupBy", "owner");
            d.putArray("metrics").add("current_balance");
        })).contains("customCharts[0].definition");
        assertThat(error(c -> {
            ObjectNode chart = (ObjectNode) widget(c).get("chart");
            chart.put("kind", "custom");
            chart.putObject("definition").put("groupBy", "time").putArray("metrics")
                    .add("income").add("expense").add("allocation").add("remaining");
        })).contains("metrics");
    }
}
