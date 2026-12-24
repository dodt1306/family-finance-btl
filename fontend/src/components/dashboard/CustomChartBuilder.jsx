import { useMemo, useState } from "react";
import Modal from "@/components/Modal";
import {
  DIMENSION_LABELS, METRIC_LABELS, SHARE_VISUALS, TIME_VISUALS, VISUAL_LABELS,
} from "@/constants/chartCatalog";
import ChartPreview from "./ChartPreview";
import { FILTER_DEFS, MultiSelect } from "./WidgetSettingsPanel";

const MAX_CUSTOM = 50;
const KIND_LABEL = { FLOW: "theo kỳ", BALANCE: "số dư cuối kỳ", SNAPSHOT: "hiện tại", SCHEDULE: "lịch tương lai" };

/** Tổ hợp hợp lệ theo đúng quy tắc backend MetricRegistry (data-model §5). */
function compatibility(metrics, selected) {
  const sel = selected.map((k) => metrics.find((m) => m.key === k)).filter(Boolean);
  const kinds = new Set(sel.map((m) => m.kind));
  const dims = sel.length ? sel.reduce((acc, m) => acc.filter((d) => m.dimensions.includes(d)), sel[0].dimensions) : [];
  const mixed = kinds.size > 1;
  return { sel, kinds, dims: mixed ? dims.filter((d) => d === "time") : dims, mixed };
}

/** Lý do không chọn thêm được chỉ số, null nếu chọn được. */
function metricBlocked(m, selected, metrics) {
  if (selected.includes(m.key)) return null;
  if (selected.length >= 3) return "Tối đa 3 chỉ số";
  const { kinds } = compatibility(metrics, selected);
  if (!kinds.size) return null;
  const all = new Set([...kinds, m.kind]);
  const ok = all.size === 1 || [...all].every((k) => k === "FLOW" || k === "BALANCE");
  return ok ? null : `Không ghép được chỉ số ${KIND_LABEL[m.kind]} với chỉ số đã chọn`;
}

/**
 * 008 FR-010a: tự tạo biểu đồ — ghép 1–3 chỉ số có sẵn với một cách nhóm, bộ lọc (lưu cùng định nghĩa),
 * kiểu hiển thị; xem trước trực tiếp; thêm vào trang hoặc lưu vào thư viện "Của gia đình" (tối đa 50).
 * Không có chỉ số tự gõ công thức.
 */
export default function CustomChartBuilder({ initial, catalog, lookups, env, palette, hide, customCount, onAddToPage, onSaveToLibrary, onClose }) {
  const [selected, setSelected] = useState(initial?.definition?.metrics || []);
  const [groupBy, setGroupBy] = useState(initial?.definition?.groupBy || "time");
  const [visual, setVisual] = useState(initial?.definition?.visual || "bar");
  const [name, setName] = useState(initial?.name || "");
  const [description, setDescription] = useState(initial?.description || "");
  const [filters, setFilters] = useState(initial?.definition?.filters || {});
  const metrics = catalog?.metrics || [];

  const { dims } = compatibility(metrics, selected);
  const allDims = Object.keys(DIMENSION_LABELS);
  const effectiveGroup = dims.includes(groupBy) ? groupBy : dims[0] || "time";
  const snapshot = selected.length > 0 && selected.every((k) => metrics.find((m) => m.key === k)?.kind === "SNAPSHOT");
  const visuals = snapshot || effectiveGroup !== "time" ? [...new Set([...SHARE_VISUALS, ...TIME_VISUALS])] : TIME_VISUALS;
  const effectiveVisual = visuals.includes(visual) ? visual : visuals[0];
  // Chỉ bộ lọc mà mọi chỉ số đã chọn đều hỗ trợ (theo danh mục server).
  const selInfo = selected.map((k) => metrics.find((m) => m.key === k)).filter(Boolean);
  const filterDefs = selInfo.length ? FILTER_DEFS.filter((f) => selInfo.every((m) => (m.filters || []).includes(f.dim))) : [];
  const closable = selInfo.some((m) => m.kind === "BALANCE" || m.kind === "SNAPSHOT");
  const activeFilters = Object.fromEntries(Object.entries(filters).filter(([k, v]) => (
    k === "includeClosed" ? closable && v === true : filterDefs.some((f) => f.key === k) && Array.isArray(v) && v.length)));
  const definition = { metrics: selected, groupBy: effectiveGroup, visual: effectiveVisual,
    ...(Object.keys(activeFilters).length ? { filters: activeFilters } : {}) };
  const valid = selected.length > 0 && dims.includes(effectiveGroup);

  const previewWidget = useMemo(() => (valid
    ? { id: "preview", chart: { kind: "custom", definition }, w: 12, h: "M", settings: { title: name || undefined, visual: effectiveVisual } }
    : null),
  // eslint-disable-next-line react-hooks/exhaustive-deps
  [valid, selected.join(","), effectiveGroup, effectiveVisual, name, JSON.stringify(activeFilters)]);

  const toggle = (k) => setSelected((s) => (s.includes(k) ? s.filter((x) => x !== k) : [...s, k]));
  const canSaveLibrary = valid && name.trim() && (initial?.customId || customCount < MAX_CUSTOM);

  const grouped = ["FLOW", "BALANCE", "SNAPSHOT", "SCHEDULE"].map((kind) => ({ kind, list: metrics.filter((m) => m.kind === kind) }));

  return (
    <Modal open title={initial?.customId ? "Sửa biểu đồ tự tạo" : "Tự tạo biểu đồ"}
      subtitle="Ghép tối đa 3 chỉ số có sẵn, chọn cách nhóm và bộ lọc. Màu, so sánh… chỉnh ở Thiết lập sau khi thêm vào trang."
      onClose={onClose} maxWidth="sm:max-w-5xl">
      {!catalog ? (
        <p className="text-sm text-slate-500">Đang tải danh sách chỉ số…</p>
      ) : (
        <div className="flex flex-col gap-4 lg:flex-row">
          <div className="space-y-4 lg:w-96 lg:shrink-0">
            <fieldset>
              <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">1. Chỉ số ({selected.length}/3)</legend>
              <div className="max-h-64 space-y-2 overflow-auto pr-1">
                {grouped.map((g) => (
                  <div key={g.kind}>
                    <p className="text-[11px] font-medium text-slate-500">Chỉ số {KIND_LABEL[g.kind]}</p>
                    {g.list.map((m) => {
                      const blocked = metricBlocked(m, selected, metrics);
                      return (
                        <label key={m.key} className={`flex items-center gap-2 text-sm ${blocked ? "opacity-50" : ""}`} title={blocked || ""}>
                          <input type="checkbox" checked={selected.includes(m.key)} disabled={Boolean(blocked)} onChange={() => toggle(m.key)} />
                          <span>{METRIC_LABELS[m.key] || m.label}</span>
                        </label>
                      );
                    })}
                  </div>
                ))}
              </div>
            </fieldset>
            <fieldset>
              <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">2. Nhóm theo</legend>
              <div className="flex flex-wrap gap-1.5">
                {allDims.filter((d) => selected.length === 0 || d !== "none" || snapshot).map((d) => {
                  const ok = dims.includes(d);
                  return (
                    <button key={d} type="button" disabled={!ok} aria-pressed={effectiveGroup === d} onClick={() => setGroupBy(d)}
                      title={ok ? "" : "Chỉ số đã chọn không nhóm được theo chiều này"}
                      className={`rounded-full border px-2.5 py-1 text-xs ${effectiveGroup === d && ok ? "border-indigo-500 bg-indigo-50 text-indigo-700" : "border-slate-300 bg-white"} disabled:cursor-not-allowed disabled:opacity-40`}>
                      {DIMENSION_LABELS[d]}
                    </button>
                  );
                })}
              </div>
              {selected.length > 0 && dims.length < allDims.length && (
                <p className="mt-1 text-[11px] text-slate-500">
                  Mục mờ không chọn được: chỉ số đã chọn không có số liệu theo chiều đó (ví dụ số dư hiện tại không chia theo người chi).
                </p>
              )}
            </fieldset>
            <fieldset className="space-y-1.5">
              <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">3. Bộ lọc</legend>
              {selected.length === 0 && <p className="text-[11px] text-slate-500">Chọn chỉ số để thấy bộ lọc dùng được.</p>}
              {selected.length > 0 && filterDefs.length === 0 && !closable && (
                <p className="text-[11px] text-slate-500">Các chỉ số đã chọn không có bộ lọc chung.</p>
              )}
              {filterDefs.map((f) => (
                <MultiSelect key={f.key} label={f.label} options={f.options(lookups || { accountList: [], fundList: [], liabilityList: [] })}
                  value={filters[f.key] || []} onChange={(v) => setFilters((x) => ({ ...x, [f.key]: v }))} />
              ))}
              {closable && (
                <label className="flex items-center gap-2 text-sm">
                  <input type="checkbox" checked={filters.includeClosed === true}
                    onChange={(e) => setFilters((x) => ({ ...x, includeClosed: e.target.checked || undefined }))} />
                  <span>Gồm tài khoản / quỹ đã đóng</span>
                </label>
              )}
            </fieldset>
            <fieldset>
              <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">4. Kiểu hiển thị</legend>
              <div className="flex flex-wrap gap-1.5">
                {visuals.map((v) => (
                  <button key={v} type="button" aria-pressed={effectiveVisual === v} onClick={() => setVisual(v)}
                    className={`rounded-full border px-2.5 py-1 text-xs ${effectiveVisual === v ? "border-indigo-500 bg-indigo-50 text-indigo-700" : "border-slate-300 bg-white"}`}>
                    {VISUAL_LABELS[v]}
                  </button>
                ))}
              </div>
            </fieldset>
            <fieldset className="space-y-2">
              <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">5. Tên</legend>
              <input value={name} maxLength={80} onChange={(e) => setName(e.target.value)} placeholder="Ví dụ: Chi và tích lũy theo quý"
                aria-label="Tên biểu đồ" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              <input value={description} maxLength={300} onChange={(e) => setDescription(e.target.value)} placeholder="Mô tả (tùy chọn)"
                aria-label="Mô tả" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </fieldset>
          </div>
          <div className="min-w-0 flex-1 space-y-2">
            <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Xem trước</p>
            {previewWidget ? <ChartPreview widget={previewWidget} env={env} palette={palette} hide={hide} />
              : <p className="rounded-lg border border-dashed border-slate-300 p-6 text-center text-sm text-slate-500">Chọn ít nhất một chỉ số.</p>}
            <div className="flex flex-wrap items-center justify-end gap-2">
              {!initial?.customId && customCount >= MAX_CUSTOM && <span className="text-xs text-rose-600">Thư viện đã đủ 50 biểu đồ.</span>}
              <button type="button" disabled={!canSaveLibrary} onClick={() => onSaveToLibrary(definition, name.trim(), description.trim())}
                className="rounded-lg border border-indigo-600 px-3 py-1.5 text-sm font-medium text-indigo-700 hover:bg-indigo-50 disabled:opacity-50">
                {initial?.customId ? "Cập nhật trong thư viện" : "Lưu vào thư viện"}
              </button>
              <button type="button" disabled={!valid} onClick={() => onAddToPage(definition, name.trim())}
                className="rounded-lg bg-indigo-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-indigo-700 disabled:opacity-50">
                Thêm vào trang
              </button>
            </div>
          </div>
        </div>
      )}
    </Modal>
  );
}
