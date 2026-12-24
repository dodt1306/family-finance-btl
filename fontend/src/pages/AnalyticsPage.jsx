import { useCallback, useEffect, useMemo, useState } from "react";
import { BarChart3, Plus } from "lucide-react";
import { accountApi, fundApi, loanApi, analyticsApi } from "@/api/api";
import { useNavigation } from "@/contexts/NavigationContext";
import { useToast } from "@/contexts/ToastContext";
import { useAnalytics } from "@/hooks/useAnalytics";
import { useDashboardConfig } from "@/hooks/useDashboardConfig";
import { buildWidgetQueries, chartDefinitionOf, effectiveSettings } from "@/constants/chartCatalog";
import { newId } from "@/constants/dashboardTemplates";
import DashboardToolbar from "@/components/dashboard/DashboardToolbar";
import WidgetGrid from "@/components/dashboard/WidgetGrid";
import WidgetFrame from "@/components/dashboard/WidgetFrame";
import WidgetSettingsPanel from "@/components/dashboard/WidgetSettingsPanel";
import ChartLibraryModal from "@/components/dashboard/ChartLibraryModal";
import CustomChartBuilder from "@/components/dashboard/CustomChartBuilder";
import PageManagerModal from "@/components/dashboard/PageManagerModal";
import RevisionHistoryPanel from "@/components/dashboard/RevisionHistoryPanel";
import ConflictDialog from "@/components/dashboard/ConflictDialog";
import { readHideAmounts } from "@/components/dashboard/HideAmountsToggle";
import { ConfirmDialog } from "@/components/manage";

export const MAX_WIDGETS_PER_PAGE = 40;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * 008: trang "Biểu đồ" — dashboard nhiều trang, cấu hình chung của gia đình (US1–US8).
 * Số liệu: một batch analyticsApi.query cho mọi ô đang hiện (useAnalytics).
 * Cấu hình: useDashboardConfig (bản nháp, lưu kèm baseVersion, xung đột, đồng bộ 30 giây).
 * Lựa chọn trong phiên (không lưu cho gia đình): khoảng thời gian chung, bộ lọc chung; "Ẩn số tiền" theo thiết bị.
 */
export default function AnalyticsPage() {
  const cfg = useDashboardConfig();
  const { navigate } = useNavigation();
  const toast = useToast();
  const config = cfg.config;

  const [activePageId, setActivePageId] = useState(null);
  const [globalRange, setGlobalRange] = useState(null);
  const [pageFilters, setPageFilters] = useState({});
  const [hideAmounts, setHideAmounts] = useState(readHideAmounts);
  const [settingsFor, setSettingsFor] = useState(null);
  const [libraryOpen, setLibraryOpen] = useState(false);
  const [builder, setBuilder] = useState(null);           // { customId? , definition? }
  const [pagesOpen, setPagesOpen] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);
  const [lookups, setLookups] = useState({ accounts: {}, funds: {}, liabilities: {}, accountList: [], fundList: [], liabilityList: [] });
  const [catalog, setCatalog] = useState(null);

  // Danh sách tên cho bộ lọc / tiêu đề phụ.
  useEffect(() => {
    let alive = true;
    Promise.allSettled([
      accountApi.list(undefined, { includeClosed: true }),
      fundApi.list(undefined, { includeClosed: true }),
      loanApi.overview(),
      analyticsApi.catalog(),
    ]).then(([a, f, l, c]) => {
      if (!alive) return;
      const accountList = a.status === "fulfilled" ? a.value || [] : [];
      const fundList = f.status === "fulfilled" ? f.value || [] : [];
      const liabilityList = l.status === "fulfilled" ? (l.value?.items || []).map((i) => ({ id: i.liabilityId, name: i.name })) : [];
      setLookups({
        accountList, fundList, liabilityList,
        accounts: Object.fromEntries(accountList.map((x) => [x.id, x.name])),
        funds: Object.fromEntries(fundList.map((x) => [x.id, x.name])),
        liabilities: Object.fromEntries(liabilityList.map((x) => [x.id, x.name])),
      });
      if (c.status === "fulfilled") setCatalog(c.value);
    });
    return () => { alive = false; };
  }, []);

  const pages = config?.pages || [];
  const page = pages.find((p) => p.id === activePageId) || pages.find((p) => p.id === config?.defaultPageId) || pages[0];
  useEffect(() => {
    if (config && (!activePageId || !pages.some((p) => p.id === activePageId))) {
      setActivePageId(config.defaultPageId || pages[0]?.id || null);
    }
  }, [config, activePageId, pages]);

  const widgets = page?.widgets || [];
  const env = useMemo(() => ({ today: new Date(), globalRange, pageFilters }), [globalRange, pageFilters]);

  const requests = useMemo(() => widgets
    .filter((w) => !w.collapsed)
    .map((w) => ({ widgetId: w.id, queries: buildWidgetQueries(w, env) }))
    .filter((r) => r.queries.length), [widgets, env]);
  const analytics = useAnalytics(requests);

  // Dữ liệu chuẩn hóa của từng ô (dùng cho ô và cho bảng thiết lập — danh sách chuỗi).
  const widgetData = useMemo(() => {
    const out = {};
    for (const w of widgets) {
      const def = chartDefinitionOf(w);
      if (!def) continue;
      const settings = effectiveSettings(def, w.settings);
      const results = analytics.resultsById[w.id];
      if (results) {
        try { out[w.id] = def.toData(results, settings); } catch (e) { out[w.id] = { error: { code: "ANALYTICS_QUERY_FAILED", message: e.message } }; }
      } else if (def.kind === "note") {
        out[w.id] = {};
      }
    }
    return out;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [widgets, analytics.version, analytics.resultsById]);

  /* ---------------- Thao tác trên bản nháp ---------------- */
  const editPage = useCallback((fn) => cfg.updateDraft((d) => {
    const p = d.pages.find((x) => x.id === page.id);
    if (p) fn(p, d);
    return d;
  }), [cfg, page]);

  const updateWidget = (w) => editPage((p) => { p.widgets = p.widgets.map((x) => (x.id === w.id ? w : x)); });
  const removeWidget = (id) => editPage((p) => { p.widgets = p.widgets.filter((x) => x.id !== id); });
  const duplicateWidget = (w) => {
    if (widgets.length >= MAX_WIDGETS_PER_PAGE) { toast.warning(`Mỗi trang tối đa ${MAX_WIDGETS_PER_PAGE} biểu đồ`); return; }
    editPage((p) => {
      const i = p.widgets.findIndex((x) => x.id === w.id);
      p.widgets.splice(i + 1, 0, { ...JSON.parse(JSON.stringify(w)), id: newId("w") });
    });
  };
  const moveWidget = (id, delta) => editPage((p) => {
    const i = p.widgets.findIndex((x) => x.id === id);
    const j = i + delta;
    if (i < 0 || j < 0 || j >= p.widgets.length) return;
    [p.widgets[i], p.widgets[j]] = [p.widgets[j], p.widgets[i]];
  });
  const addWidgets = (list) => {
    if (widgets.length + list.length > MAX_WIDGETS_PER_PAGE) { toast.warning(`Mỗi trang tối đa ${MAX_WIDGETS_PER_PAGE} biểu đồ`); return false; }
    editPage((p) => { p.widgets.push(...list); });
    return true;
  };

  /* ---------------- Bấm điểm dữ liệu → mở trang liên quan (FR-009) ---------------- */
  const drill = (def) => ({ period, group }) => {
    if (def.drill === "month" && period && /^\d{4}-\d{2}$/.test(period)) navigate("home", { initialMonth: period });
    else if (def.drill === "month" && period && /^\d{4}-\d{2}-\d{2}$/.test(period)) navigate("home", { initialMonth: period.slice(0, 7) });
    else if (def.drill === "account" && group && UUID_RE.test(group)) navigate("accounts", { openAccountId: group });
    else if (def.drill === "fund" && group && UUID_RE.test(group)) navigate("funds", { openFundId: group });
    else if (def.drill === "liability" && group && UUID_RE.test(group)) navigate("loans", { openLiabilityId: group });
  };

  const renderWidget = (w, i, dragHandleProps) => {
    const def = chartDefinitionOf(w);
    if (!def) return null; // khóa không còn trong thư viện: bỏ qua yên lặng (FR-034)
    const settings = effectiveSettings(def, w.settings);
    const data = widgetData[w.id] || null;
    const state = {
      loading: analytics.loadingIds.has(w.id),
      error: analytics.errorById[w.id],
      stale: analytics.staleIds.has(w.id),
      data,
    };
    return (
      <WidgetFrame widget={w} def={def} settings={settings} state={state} editing={cfg.isEditing}
        palette={config.palette} hide={hideAmounts} lookups={lookups} pageFilters={pageFilters}
        globalRange={def.timeBased && settings.range?.preset !== "next-12" ? globalRange : null}
        index={i} count={widgets.length} dragHandleProps={dragHandleProps}
        onChange={updateWidget} onRemove={() => removeWidget(w.id)} onDuplicate={() => duplicateWidget(w)}
        onMove={(d) => moveWidget(w.id, d)} onOpenSettings={() => setSettingsFor(w.id)}
        onRetry={() => analytics.refetch(w.id)} onDrill={drill(def)} />
    );
  };

  if (cfg.loading && !config) {
    return <div className="p-6"><div className="h-40 animate-pulse rounded-xl bg-slate-200" /></div>;
  }
  if (!config) return null;

  const settingsWidget = widgets.find((w) => w.id === settingsFor);

  return (
    <div className="mx-auto max-w-screen-2xl space-y-3 px-3 py-4 sm:px-6">
      <div className="flex items-center gap-2">
        <BarChart3 className="h-6 w-6 text-indigo-600" aria-hidden="true" />
        <h1 className="text-xl font-bold text-slate-900 sm:text-2xl">Biểu đồ</h1>
        {cfg.isEditing && <span className="rounded bg-indigo-100 px-2 py-0.5 text-xs font-medium text-indigo-700">Đang tùy chỉnh — dùng chung cho cả gia đình</span>}
      </div>
      {cfg.loadError && <p role="alert" className="rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-800">Chưa tải được cấu hình đã lưu: {cfg.loadError}. Đang hiển thị cấu hình mặc định.</p>}
      {cfg.newerVersion && (
        <p role="status" className="rounded-lg bg-sky-50 px-3 py-2 text-sm text-sky-800">
          Có phiên bản mới do {cfg.newerVersion.updatedBy?.name || "thành viên khác"} vừa lưu. Thay đổi của bạn vẫn còn; khi bấm Lưu bạn sẽ được hỏi giữ bản nào.
        </p>
      )}

      <DashboardToolbar
        pages={pages} activePageId={page?.id} onSelectPage={setActivePageId}
        editing={cfg.isEditing} isDirty={cfg.isDirty} saving={cfg.saving} meta={cfg.meta}
        onStartEdit={cfg.startEdit} onSave={cfg.save} onCancel={cfg.cancel}
        onAdd={() => setLibraryOpen(true)} onBuild={() => setBuilder({})}
        onManagePages={() => setPagesOpen(true)} onOpenHistory={() => setHistoryOpen(true)}
        onResetDefault={() => setConfirmReset(true)}
        palette={config.palette} onPaletteChange={(v) => cfg.updateDraft((d) => ({ ...d, palette: v }))}
        globalRange={globalRange} onGlobalRange={setGlobalRange}
        pageFilters={pageFilters} onPageFilters={setPageFilters} accounts={lookups.accountList}
        hideAmounts={hideAmounts} onHideAmounts={setHideAmounts}
        preview={cfg.preview} onExitPreview={() => cfg.showPreview(null)}
      />

      {widgets.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-white py-16 text-center">
          <p className="text-sm text-slate-500">Chưa có biểu đồ nào trên trang này.</p>
          <button type="button" onClick={() => { if (!cfg.isEditing) cfg.startEdit(); setLibraryOpen(true); }}
            className="mt-3 inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-indigo-700">
            <Plus className="h-4 w-4" /> Thêm biểu đồ
          </button>
        </div>
      ) : (
        <WidgetGrid widgets={widgets} editing={cfg.isEditing}
          onReorder={(list) => editPage((p) => { p.widgets = list; })} renderWidget={renderWidget} />
      )}

      {settingsWidget && (
        <WidgetSettingsPanel widget={settingsWidget} series={widgetData[settingsWidget.id]?.series || []} lookups={lookups} catalog={catalog} palette={config.palette}
          onChange={updateWidget} onClose={() => setSettingsFor(null)} />
      )}
      {libraryOpen && (
        <ChartLibraryModal customCharts={config.customCharts || []} env={env} palette={config.palette} hide={hideAmounts}
          full={widgets.length >= MAX_WIDGETS_PER_PAGE}
          onAdd={(w) => { if (addWidgets([w])) toast.success("Đã thêm biểu đồ (nhớ bấm Lưu)"); }}
          onEditCustom={(c) => { setLibraryOpen(false); setBuilder({ customId: c.id, definition: c.definition, name: c.name, description: c.description }); }}
          onRenameCustom={(id, name) => cfg.updateDraft((d) => ({ ...d, customCharts: d.customCharts.map((c) => (c.id === id ? { ...c, name } : c)) }))}
          onDeleteCustom={(id) => cfg.updateDraft((d) => ({ ...d, customCharts: d.customCharts.filter((c) => c.id !== id) }))}
          onClose={() => setLibraryOpen(false)} />
      )}
      {builder && (
        <CustomChartBuilder initial={builder} catalog={catalog} lookups={lookups} env={env} palette={config.palette} hide={hideAmounts}
          customCount={(config.customCharts || []).length}
          onAddToPage={(definition, name) => {
            const ok = addWidgets([{ id: newId("w"), chart: { kind: "custom", definition, sourceCustomId: builder.customId || null },
              w: 6, h: "M", collapsed: false, settings: { title: name || undefined, visual: definition.visual } }]);
            if (ok) { toast.success("Đã thêm biểu đồ tự tạo vào trang (nhớ bấm Lưu)"); setBuilder(null); }
          }}
          onSaveToLibrary={(definition, name, description) => {
            cfg.updateDraft((d) => {
              const list = d.customCharts || [];
              if (builder.customId) {
                return { ...d, customCharts: list.map((c) => (c.id === builder.customId ? { ...c, name, description, definition } : c)) };
              }
              return { ...d, customCharts: [...list, { id: newId("c"), name, description, definition }] };
            });
            toast.success("Đã lưu vào thư viện \"Của gia đình\" (nhớ bấm Lưu)");
            setBuilder(null);
          }}
          onClose={() => setBuilder(null)} />
      )}
      {pagesOpen && (
        <PageManagerModal config={config} onClose={() => setPagesOpen(false)}
          onApply={(nextPages, defaultPageId) => {
            cfg.updateDraft((d) => ({ ...d, pages: nextPages, defaultPageId }));
            if (!nextPages.some((p) => p.id === activePageId)) setActivePageId(nextPages[0]?.id);
            setPagesOpen(false);
          }} />
      )}
      {historyOpen && (
        <RevisionHistoryPanel currentVersion={cfg.meta.version} saving={cfg.saving}
          onPreview={(content) => { cfg.showPreview(content); setHistoryOpen(false); }}
          onRestore={async (v) => { if (await cfg.restore(v)) setHistoryOpen(false); }}
          onClose={() => setHistoryOpen(false)} />
      )}
      <ConflictDialog conflict={cfg.conflict} saving={cfg.saving} onResolve={cfg.resolveConflict} />
      <ConfirmDialog open={confirmReset} title="Khôi phục cấu hình mặc định?"
        description="Mọi trang và biểu đồ của gia đình sẽ về bộ mặc định. Bạn vẫn quay lại được bản hiện tại qua Lịch sử."
        confirmLabel="Khôi phục mặc định" onCancel={() => setConfirmReset(false)}
        onConfirm={async () => { await cfg.resetDefault(); setConfirmReset(false); }} />
    </div>
  );
}
