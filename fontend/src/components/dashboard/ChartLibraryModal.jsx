import { useMemo, useState } from "react";
import { Pencil, Plus, Search, Trash2 } from "lucide-react";
import Modal from "@/components/Modal";
import { CHART_CATALOG, CATALOG_KEYS, CHART_GROUPS, METRIC_LABELS, DIMENSION_LABELS } from "@/constants/chartCatalog";
import { catalogWidget, newId } from "@/constants/dashboardTemplates";
import { matchesQuery } from "@/utils/text";
import ChartPreview from "./ChartPreview";

/**
 * 008 FR-015 / FR-010b: thư viện biểu đồ — tìm không dấu, lọc theo chủ đề, xem trước bằng dữ liệu thật, thêm vào
 * cuối trang. Thẻ "Của gia đình": biểu đồ tự tạo đã lưu (thêm vào trang = bản sao độc lập; sửa / đổi tên / xóa).
 */
export default function ChartLibraryModal({ customCharts, env, palette, hide, full, onAdd, onEditCustom, onRenameCustom, onDeleteCustom, onClose }) {
  const [tab, setTab] = useState("catalog");
  const [query, setQuery] = useState("");
  const [group, setGroup] = useState("");
  const [selected, setSelected] = useState(CATALOG_KEYS[0]);
  const [renaming, setRenaming] = useState(null);

  const items = useMemo(() => CATALOG_KEYS.map((k) => CHART_CATALOG[k])
    .filter((c) => (!group || c.group === group) && matchesQuery(query, c.title, c.description)), [query, group]);
  const customs = useMemo(() => customCharts.filter((c) => matchesQuery(query, c.name, c.description)), [customCharts, query]);

  const previewWidget = useMemo(() => {
    if (tab === "custom") {
      const c = customCharts.find((x) => x.id === selected);
      return c ? { id: "preview", chart: { kind: "custom", definition: c.definition }, w: 12, h: "M", settings: { title: c.name, visual: c.definition.visual } } : null;
    }
    return CHART_CATALOG[selected] ? catalogWidget(selected, 12, "M") : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab, selected]);

  const add = () => {
    if (!previewWidget) return;
    if (tab === "custom") {
      const c = customCharts.find((x) => x.id === selected);
      onAdd({ id: newId("w"), chart: { kind: "custom", definition: JSON.parse(JSON.stringify(c.definition)), sourceCustomId: c.id },
        w: 6, h: "M", collapsed: false, settings: { title: c.name, visual: c.definition.visual } });
    } else {
      onAdd(catalogWidget(selected, selected === "kpi" ? 3 : selected === "cashflow_monthly" ? 12 : 6, selected === "kpi" ? "S" : "M"));
    }
  };

  return (
    <Modal open title="Thêm biểu đồ" subtitle="Biểu đồ mới được thêm vào cuối trang; bấm Lưu để lưu cho cả gia đình." onClose={onClose} maxWidth="sm:max-w-5xl">
      <div className="flex flex-col gap-3 lg:flex-row">
        <div className="lg:w-80 lg:shrink-0">
          <div className="mb-2 flex gap-1" role="tablist">
            <button type="button" role="tab" aria-selected={tab === "catalog"} onClick={() => { setTab("catalog"); setSelected(CATALOG_KEYS[0]); }}
              className={`flex-1 rounded-lg px-2 py-1.5 text-sm ${tab === "catalog" ? "bg-slate-900 text-white" : "bg-white text-slate-700"}`}>Thư viện</button>
            <button type="button" role="tab" aria-selected={tab === "custom"} onClick={() => { setTab("custom"); setSelected(customCharts[0]?.id); }}
              className={`flex-1 rounded-lg px-2 py-1.5 text-sm ${tab === "custom" ? "bg-slate-900 text-white" : "bg-white text-slate-700"}`}>
              Của gia đình ({customCharts.length})
            </button>
          </div>
          <div className="relative mb-2">
            <Search className="pointer-events-none absolute left-2 top-2.5 h-4 w-4 text-slate-400" aria-hidden="true" />
            <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Tìm biểu đồ (gõ không dấu cũng được)"
              aria-label="Tìm biểu đồ" className="w-full rounded-lg border border-slate-300 py-2 pl-8 pr-2 text-sm" />
          </div>
          {tab === "catalog" && (
            <div className="mb-2 flex flex-wrap gap-1">
              <button type="button" onClick={() => setGroup("")} className={`rounded-full px-2 py-0.5 text-xs ${!group ? "bg-indigo-600 text-white" : "bg-white text-slate-600"}`}>Tất cả</button>
              {CHART_GROUPS.map((g) => (
                <button key={g.key} type="button" onClick={() => setGroup(g.key)}
                  className={`rounded-full px-2 py-0.5 text-xs ${group === g.key ? "bg-indigo-600 text-white" : "bg-white text-slate-600"}`}>{g.label}</button>
              ))}
            </div>
          )}
          <ul className="max-h-[50vh] space-y-1 overflow-auto pr-1">
            {tab === "catalog" && items.map((c) => (
              <li key={c.key}>
                <button type="button" onClick={() => setSelected(c.key)} aria-current={selected === c.key}
                  className={`w-full rounded-lg px-2.5 py-2 text-left ${selected === c.key ? "bg-indigo-50 ring-1 ring-indigo-300" : "bg-white hover:bg-slate-50"}`}>
                  <span className="block text-sm font-medium text-slate-800">{c.title}</span>
                  <span className="block text-xs text-slate-500">{c.description}</span>
                </button>
              </li>
            ))}
            {tab === "catalog" && items.length === 0 && <li className="text-sm text-slate-500">Không có biểu đồ nào khớp.</li>}
            {tab === "custom" && customs.map((c) => (
              <li key={c.id} className={`rounded-lg px-2.5 py-2 ${selected === c.id ? "bg-indigo-50 ring-1 ring-indigo-300" : "bg-white"}`}>
                {renaming?.id === c.id ? (
                  <form className="flex gap-1" onSubmit={(e) => { e.preventDefault(); if (renaming.name.trim()) { onRenameCustom(c.id, renaming.name.trim()); setRenaming(null); } }}>
                    <input autoFocus maxLength={80} value={renaming.name} onChange={(e) => setRenaming({ ...renaming, name: e.target.value })}
                      aria-label="Tên mới" className="min-w-0 flex-1 rounded border border-slate-300 px-2 py-1 text-sm" />
                    <button type="submit" className="rounded bg-indigo-600 px-2 text-xs text-white">Lưu</button>
                  </form>
                ) : (
                  <button type="button" onClick={() => setSelected(c.id)} className="w-full text-left">
                    <span className="block text-sm font-medium text-slate-800">{c.name}</span>
                    <span className="block text-xs text-slate-500">
                      {c.definition.metrics.map((m) => METRIC_LABELS[m]).join(" + ")} · {DIMENSION_LABELS[c.definition.groupBy] || ""}
                    </span>
                  </button>
                )}
                <div className="mt-1 flex gap-2 text-xs">
                  <button type="button" onClick={() => onEditCustom(c)} className="inline-flex items-center gap-1 text-indigo-600"><Pencil className="h-3 w-3" /> Sửa</button>
                  <button type="button" onClick={() => setRenaming({ id: c.id, name: c.name })} className="text-indigo-600">Đổi tên</button>
                  <button type="button" onClick={() => { if (window.confirm(`Xóa "${c.name}" khỏi thư viện? Các ô đã đặt trên trang vẫn giữ nguyên.`)) onDeleteCustom(c.id); }}
                    className="inline-flex items-center gap-1 text-rose-600"><Trash2 className="h-3 w-3" /> Xóa</button>
                </div>
              </li>
            ))}
            {tab === "custom" && customs.length === 0 && (
              <li className="text-sm text-slate-500">Chưa có biểu đồ tự tạo nào. Dùng nút "Tự tạo" trên thanh công cụ để tạo và lưu vào đây.</li>
            )}
          </ul>
        </div>
        <div className="min-w-0 flex-1 space-y-2">
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Xem trước bằng dữ liệu thật</p>
          {previewWidget ? <ChartPreview widget={previewWidget} env={env} palette={palette} hide={hide} />
            : <p className="text-sm text-slate-500">Chọn một biểu đồ để xem trước.</p>}
          <div className="flex items-center justify-end gap-2">
            {full && <span className="text-xs text-rose-600">Trang đã đủ 40 biểu đồ.</span>}
            <button type="button" onClick={add} disabled={!previewWidget || full}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-indigo-700 disabled:opacity-50">
              <Plus className="h-4 w-4" /> Thêm vào trang
            </button>
          </div>
        </div>
      </div>
    </Modal>
  );
}
