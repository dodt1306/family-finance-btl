import { useEffect, useState } from "react";
import SidePanel from "@/components/SidePanel";
import {
  ACCOUNT_TYPE_OPTIONS, DIMENSION_LABELS, EXPENSE_GROUP_OPTIONS, FUND_TYPE_OPTIONS, GRANULARITIES, KPI_METRICS,
  METRIC_LABELS, OWNER_OPTIONS, RANGE_PRESETS, VISUAL_LABELS, chartDefinitionOf, effectiveSettings, validateRange,
} from "@/constants/chartCatalog";
import { getPalette } from "@/constants/chartPalettes";

export const FILTER_DEFS = [
  { key: "owner", dim: "owner", label: "Người chi", options: () => OWNER_OPTIONS },
  { key: "expenseGroups", dim: "expense_group", label: "Nhóm tiền ra", options: () => EXPENSE_GROUP_OPTIONS },
  { key: "accountTypes", dim: "account_type", label: "Loại tài khoản", options: () => ACCOUNT_TYPE_OPTIONS },
  { key: "accountIds", dim: "account", label: "Tài khoản / sổ", options: (l) => l.accountList.map((a) => ({ value: a.id, label: a.name })) },
  { key: "fundTypes", dim: "fund_type", label: "Loại quỹ", options: () => FUND_TYPE_OPTIONS },
  { key: "fundIds", dim: "fund", label: "Quỹ", options: (l) => l.fundList.map((f) => ({ value: f.id, label: f.name })) },
  { key: "liabilityIds", dim: "liability", label: "Khoản vay", options: (l) => l.liabilityList.map((x) => ({ value: x.id, label: x.name })) },
];

/**
 * 008 FR-021–FR-023: bảng Thiết lập của một ô. Mỗi thay đổi cập nhật bản nháp ngay nên biểu đồ xem trước tức thì;
 * chỉ khi bấm "Lưu" trên thanh công cụ mới lưu cho cả gia đình. Tùy chọn không hợp với loại biểu đồ không hiện (FR-022).
 */
export default function WidgetSettingsPanel({ widget, series = [], lookups, catalog, palette, onChange, onClose }) {
  const [rangeDraft, setRangeDraft] = useState(null);
  useEffect(() => { setRangeDraft(null); }, [widget.id]);
  const def = chartDefinitionOf(widget);
  if (!def) return null;
  const s = effectiveSettings(def, widget.settings);
  const set = (patch) => onChange({ ...widget, settings: { ...(widget.settings || {}), ...patch } });
  const setFilter = (key, values) => set({ filters: { ...(s.filters || {}), [key]: values } });
  const pal = getPalette(palette);

  const metricInfo = (m) => catalog?.metrics?.find((x) => x.key === m);
  const supportsFilter = (dim) => {
    if (!def.metrics.length) return false;
    return def.metrics.some((m) => {
      const info = metricInfo(m);
      return info ? info.filters.includes(dim) : true;
    });
  };
  const timeChart = def.timeBased && s.range?.preset !== "next-12";
  const byTime = (s.groupBy || def.dimensions?.[0] || "time") === "time";
  const isSeriesChart = ["time", "share"].includes(def.kind) || (def.kind === "maturity" && s.visual !== "timeline");
  // Khoảng tự chọn: giữ bản tạm cục bộ; chỉ ghi vào thiết lập khi hợp lệ (FR-013) để ô giữ dữ liệu đang hiển thị.
  const savedCustom = s.range && Object.prototype.hasOwnProperty.call(s.range, "from") ? s.range : null;
  const customRange = rangeDraft || savedCustom;
  const rangeError = customRange ? validateRange(customRange.from, customRange.to, s.granularity || "MONTH") : null;
  const editRange = (next) => {
    setRangeDraft(next);
    if (!validateRange(next.from, next.to, s.granularity || "MONTH")) set({ range: { from: next.from, to: next.to } });
  };

  return (
    <SidePanel open title={`Thiết lập: ${s.title || def.title}`} onClose={onClose} width="sm:max-w-md">
      <div className="space-y-5 text-sm">
        <p className="rounded-lg bg-slate-100 px-3 py-2 text-xs text-slate-600">
          Biểu đồ đổi ngay khi bạn chọn. Bấm <b>Lưu</b> trên thanh công cụ để lưu cho cả gia đình.
        </p>

        <Section title="Tiêu đề">
          <input type="text" maxLength={80} value={widget.settings?.title || ""} placeholder={def.title}
            onChange={(e) => set({ title: e.target.value || undefined })}
            className="w-full rounded-lg border border-slate-300 px-3 py-2" aria-label="Tiêu đề hiển thị" />
        </Section>

        {def.kind === "kpi" && (
          <Section title="Thẻ số">
            <Select label="Chỉ số" value={s.kpi?.metric || "income"}
              options={KPI_METRICS.map((m) => ({ value: m, label: METRIC_LABELS[m] }))}
              onChange={(v) => set({ kpi: { ...s.kpi, metric: v } })} />
            <Select label="Kỳ" value={s.kpi?.period || "this-month"}
              options={[{ value: "this-month", label: "Tháng này" }, { value: "last-month", label: "Tháng trước" }, { value: "this-year", label: "Năm nay" }]}
              onChange={(v) => set({ kpi: { ...s.kpi, period: v } })} />
            <Toggle label="So với kỳ trước" checked={s.kpi?.compareTo !== "none"}
              onChange={(c) => set({ kpi: { ...s.kpi, compareTo: c ? "previous" : "none" } })} />
            <Toggle label="Đường xu hướng 6 tháng" checked={s.kpi?.sparkline !== false}
              onChange={(c) => set({ kpi: { ...s.kpi, sparkline: c } })} />
          </Section>
        )}

        {def.kind === "note" && (
          <Section title="Nội dung">
            <textarea maxLength={2000} rows={6} value={s.note || ""} onChange={(e) => set({ note: e.target.value })}
              className="w-full rounded-lg border border-slate-300 p-2" aria-label="Nội dung ghi chú" />
          </Section>
        )}

        {def.allowedVisuals.length > 1 && (
          <Section title="Kiểu hiển thị">
            <div className="flex flex-wrap gap-1.5">
              {def.allowedVisuals.map((v) => (
                <Chip key={v} active={s.visual === v} onClick={() => set({ visual: v })}>{VISUAL_LABELS[v] || v}</Chip>
              ))}
            </div>
          </Section>
        )}

        {timeChart && (
          <Section title="Thời gian">
            <Select label="Khoảng mặc định" value={customRange ? "custom" : s.range?.preset || "last-12"}
              options={[...RANGE_PRESETS.map((p) => ({ value: p.key, label: p.label })), { value: "custom", label: "Từ tháng – đến tháng" }]}
              onChange={(v) => {
                if (v === "custom") setRangeDraft({ from: savedCustom?.from || "", to: savedCustom?.to || "" });
                else { setRangeDraft(null); set({ range: { preset: v } }); }
              }} />
            {customRange && (
              <div className="flex items-center gap-2">
                <input type="month" value={customRange.from} aria-label="Từ tháng" onChange={(e) => editRange({ ...customRange, from: e.target.value })}
                  className="rounded border border-slate-300 px-2 py-1" />
                <span>–</span>
                <input type="month" value={customRange.to} aria-label="Đến tháng" onChange={(e) => editRange({ ...customRange, to: e.target.value })}
                  className="rounded border border-slate-300 px-2 py-1" />
              </div>
            )}
            {rangeError && <p role="alert" className="text-xs text-rose-600">{rangeError}. Biểu đồ vẫn dùng khoảng đã chọn trước đó.</p>}
            {!["waterfall", "heatmap"].includes(def.kind) && (
              <Select label="Độ chi tiết" value={s.granularity || "MONTH"}
                options={GRANULARITIES.map((g) => ({ value: g.key, label: g.label }))}
                onChange={(v) => {
                  // Độ chi tiết mới làm khoảng tự chọn hiện tại không hợp lệ: không đổi (giữ dữ liệu, báo lỗi).
                  if (savedCustom && validateRange(savedCustom.from, savedCustom.to, v)) { setRangeDraft({ ...savedCustom }); return; }
                  set({ granularity: v });
                }} />
            )}
          </Section>
        )}

        {def.dimensions?.length > 1 && (
          <Section title="Nhóm theo">
            <div className="flex flex-wrap gap-1.5">
              {def.dimensions.map((d) => (
                <Chip key={d} active={(s.groupBy || def.dimensions[0]) === d} onClick={() => set({ groupBy: d })}>{DIMENSION_LABELS[d]}</Chip>
              ))}
            </div>
          </Section>
        )}

        {def.kind !== "note" && (
          <Section title="Bộ lọc">
            {FILTER_DEFS.filter((f) => supportsFilter(f.dim)).map((f) => (
              <MultiSelect key={f.key} label={f.label} options={f.options(lookups)} value={s.filters?.[f.key] || []}
                onChange={(v) => setFilter(f.key, v)} />
            ))}
            {def.metrics.some((m) => ["BALANCE", "SNAPSHOT"].includes(metricInfo(m)?.kind)) && (
              <Toggle label="Gồm tài khoản / quỹ đã đóng" checked={Boolean(s.filters?.includeClosed)}
                onChange={(c) => set({ filters: { ...(s.filters || {}), includeClosed: c || undefined } })} />
            )}
            {!FILTER_DEFS.some((f) => supportsFilter(f.dim)) && <p className="text-xs text-slate-500">Biểu đồ này không có bộ lọc.</p>}
          </Section>
        )}

        {isSeriesChart && series.length > 0 && (
          <Section title="Chuỗi số liệu và màu">
            <ul className="space-y-2">
              {series.map((x) => {
                const st = s.series?.[x.key] || {};
                const visible = typeof st.visible === "boolean" ? st.visible : !x.optional;
                return (
                  <li key={x.key} className="space-y-1">
                    <label className="flex items-center gap-2">
                      <input type="checkbox" checked={visible}
                        onChange={(e) => set({ series: { ...(s.series || {}), [x.key]: { ...st, visible: e.target.checked } } })} />
                      <span className="truncate">{x.label}</span>
                    </label>
                    <div className="flex gap-1 pl-6" role="radiogroup" aria-label={`Màu của ${x.label}`}>
                      {pal.colors.map((c, i) => (
                        <button key={c} type="button" role="radio" aria-checked={st.color === i} aria-label={`Màu ${i + 1}`}
                          onClick={() => set({ series: { ...(s.series || {}), [x.key]: { ...st, color: i } } })}
                          className={`h-5 w-5 rounded-full ${st.color === i ? "ring-2 ring-offset-1 ring-slate-800" : ""}`} style={{ background: c }} />
                      ))}
                    </div>
                  </li>
                );
              })}
            </ul>
          </Section>
        )}

        {isSeriesChart && (
          <Section title="Giá trị">
            <div className="flex flex-wrap gap-1.5">
              <Chip active={!s.valueMode || s.valueMode === "amount"} onClick={() => set({ valueMode: "amount" })}>Số tiền</Chip>
              {def.timeBased && <Chip active={s.valueMode === "cumulative"} onClick={() => set({ valueMode: "cumulative" })}>Lũy kế</Chip>}
              <Chip active={s.valueMode === "percent"} onClick={() => set({ valueMode: "percent" })}>Tỷ trọng %</Chip>
            </div>
            {timeChart && byTime && (
              <Select label="So sánh" value={s.compare || "none"}
                options={[{ value: "none", label: "Không" }, { value: "PREVIOUS", label: "Kỳ trước" }, { value: "YOY", label: "Cùng kỳ năm trước" }]}
                onChange={(v) => set({ compare: v })} />
            )}
          </Section>
        )}

        {isSeriesChart && !["pie", "donut", "table"].includes(s.visual) && (
          <Section title="Đường tham chiếu và cảnh báo">
            <Toggle label="Đường trung bình của khoảng" checked={(s.referenceLines || []).some((r) => r.type === "average")}
              onChange={(c) => set({ referenceLines: c
                ? [...(s.referenceLines || []), { type: "average" }].slice(0, 3)
                : (s.referenceLines || []).filter((r) => r.type !== "average") })} />
            {(s.referenceLines || []).map((r, i) => (r.type === "fixed" ? (
              <div key={i} className="flex items-center gap-2">
                <input type="number" value={r.value ?? ""} placeholder="Mức (VND)" aria-label="Giá trị đường tham chiếu"
                  onChange={(e) => set({ referenceLines: s.referenceLines.map((x, j) => (j === i ? { ...x, value: e.target.value === "" ? "" : Number(e.target.value) } : x)) })}
                  className="w-32 rounded border border-slate-300 px-2 py-1" />
                <input type="text" value={r.label || ""} placeholder="Nhãn (ví dụ Mục tiêu)" maxLength={40} aria-label="Nhãn đường tham chiếu"
                  onChange={(e) => set({ referenceLines: s.referenceLines.map((x, j) => (j === i ? { ...x, label: e.target.value } : x)) })}
                  className="min-w-0 flex-1 rounded border border-slate-300 px-2 py-1" />
                <button type="button" aria-label="Xóa đường này" className="text-rose-600"
                  onClick={() => set({ referenceLines: s.referenceLines.filter((_, j) => j !== i) })}>✕</button>
              </div>
            ) : null))}
            {(s.referenceLines || []).length < 3 && (
              <button type="button" className="text-xs text-indigo-600"
                onClick={() => set({ referenceLines: [...(s.referenceLines || []), { type: "fixed", value: "", label: "" }] })}>
                + Thêm mức tự nhập (ví dụ mục tiêu chi tiêu)
              </button>
            )}
            <div className="flex items-center gap-2">
              <span className="text-xs text-slate-600">Tô cảnh báo khi giá trị</span>
              <select value={s.threshold?.op || "gt"} aria-label="Điều kiện cảnh báo"
                onChange={(e) => set({ threshold: { ...(s.threshold || {}), op: e.target.value } })}
                className="rounded border border-slate-300 px-1 py-1 text-xs">
                <option value="gt">lớn hơn</option>
                <option value="lt">nhỏ hơn</option>
              </select>
              <input type="number" value={s.threshold?.value ?? ""} placeholder="Mức" aria-label="Mức cảnh báo"
                onChange={(e) => set({ threshold: e.target.value === "" ? null : { ...(s.threshold || {}), op: s.threshold?.op || "gt", value: Number(e.target.value) } })}
                className="w-28 rounded border border-slate-300 px-2 py-1" />
            </div>
            {def.kind !== "share" && series.length > 1 && (
              <Select label="Áp ngưỡng cho chuỗi" value={s.threshold?.seriesKey || ""}
                options={[{ value: "", label: "Chuỗi hiện đầu tiên" }, ...series.map((x) => ({ value: x.key, label: x.label }))]}
                onChange={(v) => set({ threshold: { ...(s.threshold || { op: "gt" }), seriesKey: v || undefined } })} />
            )}
          </Section>
        )}

        {isSeriesChart && (
          <Section title="Hiển thị">
            <Toggle label="Hiện nhãn giá trị" checked={Boolean(s.showLabels)} onChange={(c) => set({ showLabels: c })} />
            <Toggle label="Hiện chú giải" checked={s.showLegend !== false} onChange={(c) => set({ showLegend: c })} />
            <Select label="Định dạng số" value={s.numberFormat || "short"}
              options={[{ value: "short", label: "Rút gọn (350 tr, 1,2 tỷ)" }, { value: "full", label: "Đầy đủ" }]}
              onChange={(v) => set({ numberFormat: v })} />
            <Select label="Sắp xếp" value={s.sort || "none"}
              options={[{ value: "none", label: "Mặc định" }, { value: "value-desc", label: "Giá trị giảm dần" },
                { value: "value-asc", label: "Giá trị tăng dần" }, { value: "name", label: "Theo tên" }]}
              onChange={(v) => set({ sort: v })} />
            <Select label="Top N + Khác" value={s.topN ? String(s.topN) : ""}
              options={[{ value: "", label: "Tự động" }, ...[3, 5, 7, 10, 15, 20].map((n) => ({ value: String(n), label: `Top ${n}` }))]}
              onChange={(v) => set({ topN: v ? Number(v) : null })} />
          </Section>
        )}
      </div>
    </SidePanel>
  );
}

/** Một nhóm thiết lập có tiêu đề. */
function Section({ title, children }) {
  return (
    <fieldset className="space-y-2">
      <legend className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">{title}</legend>
      {children}
    </fieldset>
  );
}

/** Nút chọn dạng nhãn. */
function Chip({ active, onClick, children }) {
  return (
    <button type="button" aria-pressed={active} onClick={onClick}
      className={`rounded-full border px-2.5 py-1 text-xs ${active ? "border-indigo-500 bg-indigo-50 text-indigo-700" : "border-slate-300 bg-white text-slate-700 hover:bg-slate-50"}`}>
      {children}
    </button>
  );
}

/** Ô chọn một giá trị. */
function Select({ label, value, options, onChange }) {
  return (
    <label className="flex items-center justify-between gap-2">
      <span className="text-xs text-slate-600">{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value)} className="max-w-[60%] rounded border border-slate-300 bg-white px-2 py-1 text-sm">
        {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
      </select>
    </label>
  );
}

/** Công tắc bật / tắt. */
function Toggle({ label, checked, onChange }) {
  return (
    <label className="flex items-center gap-2">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
      <span>{label}</span>
    </label>
  );
}

/** Ô chọn nhiều giá trị. */
export function MultiSelect({ label, options, value, onChange }) {
  return (
    <details className="rounded-lg border border-slate-200 bg-white">
      <summary className="cursor-pointer px-2 py-1.5 text-xs text-slate-700">
        {label}: {value.length ? `${value.length} đã chọn` : "tất cả"}
      </summary>
      <div className="max-h-40 space-y-1 overflow-auto px-2 pb-2">
        {options.length === 0 && <p className="text-xs text-slate-400">Không có mục nào.</p>}
        {options.map((o) => (
          <label key={o.value} className="flex items-center gap-2 text-xs">
            <input type="checkbox" checked={value.includes(o.value)}
              onChange={(e) => onChange(e.target.checked ? [...value, o.value] : value.filter((v) => v !== o.value))} />
            <span className="truncate">{o.label}</span>
          </label>
        ))}
        {value.length > 0 && <button type="button" className="text-xs text-indigo-600" onClick={() => onChange([])}>Bỏ chọn</button>}
      </div>
    </details>
  );
}
