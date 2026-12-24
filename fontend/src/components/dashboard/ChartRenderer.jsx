import { useMemo } from "react";
import { applyClientTransforms } from "@/utils/chartTransforms";
import CartesianChart from "./renderers/CartesianChart";
import PieChart from "./renderers/PieChart";
import DataTable from "./renderers/DataTable";
import KpiCard from "./renderers/KpiCard";
import WaterfallChart from "./renderers/WaterfallChart";
import HeatmapCalendar from "./renderers/HeatmapCalendar";
import MaturityTimeline from "./renderers/MaturityTimeline";
import ProgressList from "./renderers/ProgressList";
import NoteWidget from "./renderers/NoteWidget";
import { colorMap } from "./renderers/chartCommon";

/**
 * Chọn renderer theo settings.visual và áp các tùy chọn chỉ ở client (lũy kế / % / sắp xếp / Top N / ngưỡng /
 * đường tham chiếu) — không gọi lại server (research R10, SC-003). asTable = nút "Xem dạng bảng".
 */
export default function ChartRenderer({ def, data, settings, palette, hide, height, asTable, editing, onSettingsChange, onDrill }) {
  const visual = asTable ? "table" : settings.visual;
  const categorical = ["pie", "donut", "stacked-bar", "stacked-area", "line", "area", "bar"].includes(visual);
  const transformed = useMemo(
    () => (data && data.series ? applyClientTransforms(data, settings, { categorical }) : { series: [], compare: [] }),
    [data, settings, categorical],
  );
  const colors = useMemo(() => colorMap(data?.series || [], settings, palette), [data, settings, palette]);

  if (def.kind === "note") {
    return <NoteWidget text={settings.note} editing={editing}
      onChange={(note) => onSettingsChange && onSettingsChange({ ...settings, note })} />;
  }
  if (!data) return null;
  if (def.kind === "kpi" && data.kpi) return <KpiCard kpi={data.kpi} palette={palette} hide={hide} />;
  if (def.kind === "waterfall" && data.waterfall) {
    if (visual === "table") {
      const series = data.waterfall.steps.map((s) => ({ key: s.key, label: s.label, values: [s.value], unit: "VND" }));
      return <DataTable data={{ periods: null }} series={series} hide={hide} />;
    }
    return <WaterfallChart waterfall={data.waterfall} settings={settings} palette={palette} hide={hide} height={height} onDrill={onDrill} />;
  }
  if (def.kind === "maturity" && data.maturity && visual === "timeline") {
    return <MaturityTimeline maturity={data.maturity} palette={palette} hide={hide} onDrill={onDrill} />;
  }
  if (def.kind === "progress" && data.progress && visual === "progress") {
    return <ProgressList progress={data.progress} palette={palette} hide={hide} onDrill={onDrill} />;
  }
  if (def.kind === "heatmap" && visual === "heatmap") {
    return <HeatmapCalendar data={data} series={data.series} hide={hide} onDrill={onDrill} />;
  }

  const { series, compare } = transformed;
  if (visual === "table") {
    return <DataTable data={data} series={series} compare={compare} hide={hide} onDrill={onDrill}
      flowTotals={settings.valueMode !== "cumulative"} />;
  }
  if (visual === "pie" || visual === "donut") {
    return <PieChart series={series} colors={colors} settings={settings} hide={hide} height={height} onDrill={onDrill} />;
  }
  return (
    <CartesianChart data={data} series={series} compare={settings.compare && settings.compare !== "none" ? compare : []}
      colors={colors} settings={settings} palette={palette} hide={hide} height={height} onDrill={onDrill} />
  );
}
