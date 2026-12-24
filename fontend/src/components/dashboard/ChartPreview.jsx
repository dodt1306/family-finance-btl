import { useMemo } from "react";
import { useAnalytics } from "@/hooks/useAnalytics";
import { buildWidgetQueries, chartDefinitionOf, effectiveSettings } from "@/constants/chartCatalog";
import WidgetFrame from "./WidgetFrame";

/** Xem trước một ô bằng dữ liệu thật của gia đình (thư viện / công cụ tự tạo). Không lưu gì. */
export default function ChartPreview({ widget, env, palette, hide }) {
  const def = chartDefinitionOf(widget);
  const queries = useMemo(() => (def ? buildWidgetQueries(widget, env) : []), [def, widget, env]);
  const requests = useMemo(() => (queries.length ? [{ widgetId: "preview", queries }] : []), [queries]);
  const analytics = useAnalytics(requests);
  if (!def) return null;
  const settings = effectiveSettings(def, widget.settings);
  const results = analytics.resultsById.preview;
  let data = def.kind === "note" ? {} : null;
  if (results) {
    try { data = def.toData(results, settings); } catch (e) { data = { error: { code: "ANALYTICS_QUERY_FAILED", message: e.message } }; }
  }
  return (
    <WidgetFrame widget={{ ...widget, h: "M" }} def={def} settings={settings} palette={palette} hide={hide}
      state={{ loading: analytics.loadingIds.has("preview"), error: analytics.errorById.preview, data }}
      editing={false} lookups={{}} index={0} count={1}
      onChange={() => {}} onRemove={() => {}} onDuplicate={() => {}} onMove={() => {}} onOpenSettings={() => {}}
      onRetry={() => analytics.refetch("preview")} />
  );
}
