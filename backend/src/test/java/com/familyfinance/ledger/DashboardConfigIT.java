package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.dashboard.DashboardConfigResponse;
import com.familyfinance.dto.dashboard.DashboardRevisionItem;
import com.familyfinance.dto.dashboard.RestoreDashboardConfigRequest;
import com.familyfinance.dto.dashboard.SaveDashboardConfigRequest;
import com.familyfinance.service.dashboard.DashboardConfigService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 008 T055 / T075: cấu hình dashboard chung của gia đình — lưu theo baseVersion, xung đột 409, giới hạn,
 * lịch sử, khôi phục, cắt bớt, cô lập gia đình (FR-027–FR-033, SC-005–SC-007).
 */
class DashboardConfigIT extends AbstractLedgerIT {

    @Autowired
    DashboardConfigService service;

    @Autowired
    ObjectMapper om;

    private ObjectNode config(String... widgetKeys) {
        ObjectNode c = om.createObjectNode();
        c.put("schemaVersion", 1);
        c.put("palette", "default");
        c.put("defaultPageId", "p_overview");
        ArrayNode pages = c.putArray("pages");
        ObjectNode page = pages.addObject();
        page.put("id", "p_overview");
        page.put("name", "Tổng quan");
        ArrayNode widgets = page.putArray("widgets");
        int i = 0;
        for (String key : widgetKeys) {
            ObjectNode w = widgets.addObject();
            w.put("id", "w_" + (i++));
            w.putObject("chart").put("kind", "catalog").put("key", key);
            w.put("w", 6);
            w.put("h", "M");
            w.putObject("settings");
        }
        c.putArray("customCharts");
        return c;
    }

    private DashboardConfigResponse save(int base, JsonNode content) {
        SaveDashboardConfigRequest r = new SaveDashboardConfigRequest();
        r.setBaseVersion(base);
        r.setContent(content);
        r.setAction("SAVE");
        return service.save(r);
    }

    private static String code(Runnable r) {
        try {
            r.run();
        } catch (BusinessException e) {
            return e.getCode();
        }
        return null;
    }

    @Test
    void saveIsSharedByFamily_conflictsAreDetected_otherFamiliesIsolated() {
        UUID fam = newFamily();
        UUID a = newUser(fam);
        UUID b = newUser(fam);
        loginAs(a, fam);
        assertThat(service.get().getVersion()).isZero();
        assertThat(service.get().getContent()).isNull();

        DashboardConfigResponse v1 = save(0, config("cashflow_monthly"));
        assertThat(v1.getVersion()).isEqualTo(1);
        assertThat(v1.getUpdatedBy().getId()).isEqualTo(a);

        loginAs(b, fam);
        assertThat(service.get().getContent()).isEqualTo(config("cashflow_monthly"));
        DashboardConfigResponse v2 = save(1, config("cashflow_monthly", "remaining_monthly"));
        assertThat(v2.getVersion()).isEqualTo(2);
        assertThat(service.version().getVersion()).isEqualTo(2);

        // A vẫn đang ở bản 1 → xung đột, kèm bản hiện tại
        loginAs(a, fam);
        BusinessException ex = null;
        try {
            save(1, config("balance_by_account"));
        } catch (BusinessException e) {
            ex = e;
        }
        assertThat(ex).isNotNull();
        assertThat(ex.getCode()).isEqualTo("DASHBOARD_CONFIG_CONFLICT");
        assertThat(((DashboardConfigResponse) ex.getDetails()).getVersion()).isEqualTo(2);
        assertThat(code(() -> save(0, config("x")))).isEqualTo("DASHBOARD_CONFIG_CONFLICT");

        // Gia đình khác không thấy
        UUID other = newFamily();
        loginAs(newUser(other), other);
        assertThat(service.get().getVersion()).isZero();

        Integer revisions = jdbc.queryForObject(
                "SELECT count(*) FROM dashboard_config_revisions WHERE family_id = ?", Integer.class, fam);
        assertThat(revisions).isEqualTo(2);
    }

    @Test
    void limitsAreEnforced() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);

        ObjectNode tooManyPages = config();
        ArrayNode pages = (ArrayNode) tooManyPages.get("pages");
        for (int i = 0; i < 10; i++) {
            ObjectNode p = pages.addObject();
            p.put("id", "p_" + i);
            p.put("name", "Trang " + i);
            p.putArray("widgets");
        }
        assertThat(code(() -> save(0, tooManyPages))).isEqualTo("DASHBOARD_CONFIG_INVALID");

        String[] keys = new String[41];
        java.util.Arrays.fill(keys, "cashflow_monthly");
        assertThat(code(() -> save(0, config(keys)))).isEqualTo("DASHBOARD_CONFIG_INVALID");

        ObjectNode customs = config();
        ArrayNode cc = (ArrayNode) customs.get("customCharts");
        for (int i = 0; i < 51; i++) {
            ObjectNode c = cc.addObject();
            c.put("id", "c_" + i);
            c.put("name", "Tự tạo " + i);
            c.putObject("definition").put("groupBy", "time").putArray("metrics").add("expense");
        }
        assertThat(code(() -> save(0, customs))).isEqualTo("DASHBOARD_CONFIG_INVALID");

        ObjectNode big = config();
        big.put("padding", "x".repeat(270_000));
        assertThat(code(() -> save(0, big))).isEqualTo("DASHBOARD_CONFIG_INVALID");

        ObjectNode badDefinition = config();
        ObjectNode bad = ((ArrayNode) badDefinition.get("customCharts")).addObject();
        bad.put("id", "c_bad");
        bad.put("name", "Sai");
        bad.putObject("definition").put("groupBy", "owner").putArray("metrics").add("current_balance");
        assertThat(code(() -> save(0, badDefinition))).isEqualTo("DASHBOARD_CONFIG_INVALID");

        assertThat(service.get().getVersion()).isZero();
    }

    @Test
    void revisionsRestoreResetAndPruning() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        ObjectNode first = config("cashflow_monthly");
        save(0, first);
        save(1, config("cashflow_monthly", "remaining_monthly"));

        List<DashboardRevisionItem> list = service.revisions(20);
        assertThat(list).extracting(DashboardRevisionItem::getVersion).containsExactly(2, 1);
        assertThat(list.get(0).getSummary()).contains("Thêm 1 biểu đồ");
        assertThat(list.get(0).getCreatedBy().getName()).isNotBlank();
        assertThat(list.get(0).getContent()).isNull();
        assertThat(code(() -> service.revision(99))).isEqualTo("DASHBOARD_REVISION_NOT_FOUND");

        RestoreDashboardConfigRequest restore = new RestoreDashboardConfigRequest();
        restore.setBaseVersion(2);
        restore.setVersion(1);
        DashboardConfigResponse v3 = service.restore(restore);
        assertThat(v3.getVersion()).isEqualTo(3);
        assertThat(v3.getContent()).isEqualTo(first);
        DashboardRevisionItem r3 = service.revisions(1).get(0);
        assertThat(r3.getAction()).isEqualTo("RESTORE");
        assertThat(r3.getRestoredFromVersion()).isEqualTo(1);

        restore.setBaseVersion(1);
        assertThat(code(() -> service.restore(restore))).isEqualTo("DASHBOARD_CONFIG_CONFLICT");

        SaveDashboardConfigRequest reset = new SaveDashboardConfigRequest();
        reset.setBaseVersion(3);
        reset.setContent(config("cashflow_monthly", "balance_by_account"));
        reset.setAction("RESET_DEFAULT");
        service.save(reset);
        assertThat(service.revisions(1).get(0).getAction()).isEqualTo("RESET_DEFAULT");

        int version = 4;
        for (int i = 0; i < 55; i++) {
            save(version, config(i % 2 == 0 ? "remaining_monthly" : "cashflow_monthly"));
            version++;
        }
        Integer kept = jdbc.queryForObject(
                "SELECT count(*) FROM dashboard_config_revisions WHERE family_id = ?", Integer.class, fam);
        assertThat(kept).isEqualTo(50);
        assertThat(service.revisions(100)).hasSize(50);
    }
}
