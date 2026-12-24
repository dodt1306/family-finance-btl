import { CHART_CATALOG, METRIC_KIND, TIME_VISUALS, SHARE_VISUALS, chartDefinitionOf } from "@/constants/chartCatalog";
import { PALETTES } from "@/constants/chartPalettes";

const WIDTHS = [3, 4, 6, 8, 9, 12];
const HEIGHTS = ["S", "M", "L"];

/**
 * 008 FR-034: đưa tài liệu cấu hình về schemaVersion 1 và xử lý mềm các tham chiếu không còn hợp lệ.
 * Trả { content, dropped: string[], replaced: string[] } — dropped: ô bị bỏ; replaced: thiết lập được đưa về mặc định.
 * Bản nâng cấp chỉ được lưu khi người dùng bấm "Lưu".
 */
export function migrateConfig(input) {
  const dropped = [];
  const replaced = [];
  const content = JSON.parse(JSON.stringify(input || {}));
  content.schemaVersion = 1;
  if (!PALETTES[content.palette]) {
    if (content.palette) replaced.push("bảng màu");
    content.palette = "default";
  }
  content.customCharts = (content.customCharts || []).filter((c) => {
    const ok = c?.definition?.metrics?.length && c.definition.metrics.every((m) => METRIC_KIND[m]);
    if (!ok) dropped.push(c?.name || "biểu đồ tự tạo");
    return ok;
  });
  content.pages = (content.pages || []).map((p) => ({
    ...p,
    widgets: (p.widgets || []).filter((w) => {
      if (w?.chart?.kind === "catalog" && !CHART_CATALOG[w.chart.key]) {
        dropped.push(w.settings?.title || w.chart.key);
        return false;
      }
      if (w?.chart?.kind === "custom" && !(w.chart.definition?.metrics || []).every((m) => METRIC_KIND[m])) {
        dropped.push(w.settings?.title || "biểu đồ tự tạo");
        return false;
      }
      return Boolean(w?.chart);
    }).map((w) => {
      const out = { ...w, settings: { ...(w.settings || {}) } };
      if (!WIDTHS.includes(out.w)) { out.w = 6; replaced.push(`kích thước "${w.settings?.title || w.chart.key}"`); }
      if (!HEIGHTS.includes(out.h)) out.h = "M";
      const def = chartDefinitionOf(out);
      const visual = out.settings.visual;
      const allowed = def?.allowedVisuals || [...TIME_VISUALS, ...SHARE_VISUALS];
      if (visual && !allowed.includes(visual)) {
        delete out.settings.visual;
        replaced.push(`kiểu hiển thị "${w.settings?.title || def?.title || w.chart.key}"`);
      }
      if (out.settings.groupBy && def && def.dimensions?.length && !def.dimensions.includes(out.settings.groupBy)) {
        delete out.settings.groupBy;
        replaced.push(`cách nhóm "${w.settings?.title || def.title}"`);
      }
      return out;
    }),
  }));
  if (!content.pages.length) {
    content.pages = [{ id: "p_overview", name: "Tổng quan", widgets: [] }];
  }
  if (!content.pages.some((p) => p.id === content.defaultPageId)) {
    content.defaultPageId = content.pages[0].id;
  }
  return { content, dropped, replaced };
}
