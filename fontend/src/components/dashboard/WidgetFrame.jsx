import { useState } from "react";
import {
  ArrowDown, ArrowUp, ChevronDown, ChevronUp, Copy, GripVertical, MoreVertical, RefreshCw, Settings2, Table2, Trash2,
} from "lucide-react";
import { describeApiError } from "@/utils/apiErrors";
import { DIMENSION_LABELS, METRIC_LABELS, OWNER_OPTIONS, EXPENSE_GROUP_OPTIONS, ACCOUNT_TYPE_OPTIONS, FUND_TYPE_OPTIONS, rangeLabel, GRANULARITIES } from "@/constants/chartCatalog";
import { INK } from "@/constants/chartPalettes";
import ChartRenderer from "./ChartRenderer";

/** Lớp Tailwind tĩnh (Tailwind không sinh lớp động). Điện thoại: mọi ô một cột (FR-017). */
export const WIDTH_CLASS = {
  3: "col-span-12 md:col-span-6 xl:col-span-3",
  4: "col-span-12 md:col-span-6 xl:col-span-4",
  6: "col-span-12 md:col-span-6",
  8: "col-span-12 xl:col-span-8",
  9: "col-span-12 xl:col-span-9",
  12: "col-span-12",
};
export const HEIGHT_PX = { S: 160, M: 260, L: 380 };
export const WIDTH_OPTIONS = [
  { w: 3, label: "¼" }, { w: 4, label: "⅓" }, { w: 6, label: "½" }, { w: 8, label: "⅔" }, { w: 9, label: "¾" }, { w: 12, label: "Toàn hàng" },
];
export const HEIGHT_OPTIONS = [{ h: "S", label: "Thấp" }, { h: "M", label: "Vừa" }, { h: "L", label: "Cao" }];

const FILTER_LABELS = { owner: "người chi", account: "tài khoản", account_type: "loại tài khoản", fund: "quỹ",
  fund_type: "loại quỹ", expense_group: "nhóm tiền ra", liability: "khoản vay", include_closed: "gồm mục đã đóng", compare: "so sánh kỳ" };

/** Câu tóm tắt bộ lọc đang áp dụng. */
function filterSummary(filters = {}, lookups = {}) {
  const parts = [];
  const names = (ids, map) => ids.map((id) => map?.[id] || "?").join(", ");
  const opt = (vals, options) => vals.map((v) => options.find((o) => o.value === v)?.label || v).join(", ");
  if (filters.owner?.length) parts.push(opt(filters.owner, OWNER_OPTIONS));
  if (filters.expenseGroups?.length) parts.push(opt(filters.expenseGroups, EXPENSE_GROUP_OPTIONS));
  if (filters.accountTypes?.length) parts.push(opt(filters.accountTypes, ACCOUNT_TYPE_OPTIONS));
  if (filters.fundTypes?.length) parts.push(opt(filters.fundTypes, FUND_TYPE_OPTIONS));
  if (filters.accountIds?.length) parts.push(names(filters.accountIds, lookups.accounts));
  if (filters.fundIds?.length) parts.push(names(filters.fundIds, lookups.funds));
  if (filters.liabilityIds?.length) parts.push(names(filters.liabilityIds, lookups.liabilities));
  return parts.join(" · ");
}

/** Biểu đồ có dữ liệu để vẽ không. */
export function isEmptyData(def, data) {
  if (!data || data.error) return false;
  if (def.kind === "note" || def.kind === "kpi") return false;
  if (def.kind === "waterfall") return data.waterfall?.steps?.every((s) => !s.value);
  if (def.kind === "maturity") return !data.maturity?.items?.length && !data.maturity?.incomplete?.length;
  if (def.kind === "progress") return false;
  const series = data.series || [];
  return !series.length || series.every((s) => s.values.every((v) => v === null || v === undefined || Number(v) === 0));
}

const EMPTY_HINT = {
  cashflow: "Chưa có giao dịch trong khoảng này. Ghi thu / chi ở trang Home.",
  accounts: "Chưa có số dư. Thêm tài khoản ở trang Tài khoản.",
  savings: "Chưa có sổ tiết kiệm. Thêm tài khoản loại Tiết kiệm ở trang Tài khoản.",
  funds: "Chưa có quỹ. Tạo quỹ ở trang Quỹ.",
  loans: "Chưa có khoản vay.",
};

/**
 * Khung một ô: tiêu đề + tiêu đề phụ (khoảng, bộ lọc, mục không áp dụng), trạng thái đang tải / chưa có dữ liệu /
 * lỗi / chưa hỗ trợ / chưa cập nhật (FR-008), menu ô ở chế độ chỉnh (US5), nút "Xem dạng bảng".
 */
export default function WidgetFrame({
  widget, def, settings, state, editing, palette, hide, lookups, globalRange, pageFilters,
  onChange, onRemove, onDuplicate, onMove, onOpenSettings, onRetry, onDrill, dragHandleProps, index, count,
}) {
  const [menuOpen, setMenuOpen] = useState(false);
  const [asTable, setAsTable] = useState(false);
  const KPI_PERIOD = { "this-month": "tháng này", "last-month": "tháng trước", "this-year": "năm nay" };
  const title = settings.title || (def.kind === "kpi"
    ? `${METRIC_LABELS[settings.kpi?.metric] || def.title}${["savings_due_soon_count", "fund_negative_count"].includes(settings.kpi?.metric) ? "" : ` ${KPI_PERIOD[settings.kpi?.period] || "tháng này"}`}`
    : def.title);
  // Thẻ số gọn hơn biểu đồ (số + so sánh + sparkline).
  const height = def.kind === "kpi" ? { S: 88, M: 120, L: 160 }[widget.h] || 88 : HEIGHT_PX[widget.h] || HEIGHT_PX.M;
  const data = state?.data;
  const errorCode = data?.error?.code;

  const subtitle = [];
  if (def.timeBased && settings.range?.preset !== "next-12") {
    subtitle.push(globalRange ? `${rangeLabel(globalRange)} (khoảng chung)` : rangeLabel(settings.range || { preset: "last-12" }));
    if (settings.granularity && settings.granularity !== "MONTH") {
      subtitle.push(`theo ${GRANULARITIES.find((g) => g.key === settings.granularity)?.label.toLowerCase()}`);
    }
  }
  if (settings.groupBy && settings.groupBy !== "time" && settings.groupBy !== "none") {
    subtitle.push(`nhóm theo ${DIMENSION_LABELS[settings.groupBy]?.toLowerCase()}`);
  }
  const filters = { ...(widget.chart?.definition?.filters || {}), ...(settings.filters || {}), ...Object.fromEntries(Object.entries(pageFilters || {}).filter(([, v]) => v?.length)) };
  const fs = filterSummary(filters, lookups);
  if (fs) subtitle.push(`lọc: ${fs}`);
  if (settings.compare && settings.compare !== "none") subtitle.push(settings.compare === "YOY" ? "so cùng kỳ năm trước" : "so kỳ trước");
  if (settings.valueMode === "cumulative") subtitle.push("lũy kế");
  if (settings.valueMode === "percent") subtitle.push("tỷ trọng %");

  const notApplied = (data?.notApplied || []).filter((k) => k !== "include_closed");
  const missing = data?.missingFilterIds?.length || 0;

  const menu = [
    { label: "Thiết lập", icon: Settings2, onClick: onOpenSettings },
    { label: "Nhân bản", icon: Copy, onClick: onDuplicate },
    { label: "Lên", icon: ArrowUp, onClick: () => onMove(-1), disabled: index === 0 },
    { label: "Xuống", icon: ArrowDown, onClick: () => onMove(1), disabled: index === count - 1 },
    { label: widget.collapsed ? "Mở rộng" : "Thu gọn", icon: widget.collapsed ? ChevronDown : ChevronUp,
      onClick: () => onChange({ ...widget, collapsed: !widget.collapsed }) },
    { label: "Xóa", icon: Trash2, onClick: onRemove, danger: true },
  ];

  let body;
  if (widget.collapsed) {
    body = null;
  } else if (state?.loading && !data) {
    body = <div className="h-full animate-pulse rounded-lg bg-slate-100" aria-label="Đang tải" />;
  } else if (errorCode === "ANALYTICS_UNKNOWN_METRIC") {
    body = <Centered>Chưa hỗ trợ biểu đồ này.</Centered>;
  } else if (data?.error || state?.error) {
    body = (
      <Centered>
        <span className="text-rose-700">{describeApiError(data?.error || state?.error)}</span>
        <button type="button" onClick={onRetry} className="mt-2 inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs hover:bg-slate-50">
          <RefreshCw className="h-3.5 w-3.5" /> Thử lại
        </button>
      </Centered>
    );
  } else if (isEmptyData(def, data)) {
    body = <Centered>Chưa có dữ liệu. {EMPTY_HINT[def.group] || ""}</Centered>;
  } else {
    body = (
      <ChartRenderer def={def} data={data} settings={settings} palette={palette} hide={hide} height={height}
        asTable={asTable} editing={editing} onDrill={editing ? undefined : onDrill}
        onSettingsChange={(s) => onChange({ ...widget, settings: s })} />
    );
  }

  return (
    <section aria-label={title}
      className={`flex h-full flex-col rounded-xl border bg-white p-3 shadow-sm ${editing ? "border-indigo-200 ring-1 ring-indigo-100" : "border-slate-200"}`}>
      <header className="flex items-start gap-2">
        {editing && (
          <button type="button" {...dragHandleProps} aria-label={`Kéo để đổi vị trí: ${title}`}
            className="-ml-1 mt-0.5 cursor-grab touch-none rounded p-0.5 text-slate-400 hover:bg-slate-100 active:cursor-grabbing">
            <GripVertical className="h-4 w-4" />
          </button>
        )}
        <div className="min-w-0 flex-1">
          <h3 className="truncate text-sm font-semibold" style={{ color: INK.primary }}>{title}</h3>
          {subtitle.length > 0 && <p className="truncate text-[11px]" style={{ color: INK.muted }} title={subtitle.join(" · ")}>{subtitle.join(" · ")}</p>}
        </div>
        {state?.stale && <span className="rounded bg-amber-100 px-1.5 py-0.5 text-[10px] font-medium text-amber-800">Chưa cập nhật</span>}
        {!editing && def.kind !== "note" && def.kind !== "kpi" && data && !data.error && (
          <button type="button" onClick={() => setAsTable((v) => !v)} aria-pressed={asTable}
            title={asTable ? "Xem biểu đồ" : "Xem dạng bảng"} aria-label={asTable ? "Xem biểu đồ" : "Xem dạng bảng"}
            className={`rounded p-1 hover:bg-slate-100 ${asTable ? "text-indigo-600" : "text-slate-400"}`}>
            <Table2 className="h-4 w-4" />
          </button>
        )}
        {editing && (
          <div className="relative">
            <button type="button" onClick={() => setMenuOpen((v) => !v)} aria-haspopup="menu" aria-expanded={menuOpen}
              aria-label={`Tùy chọn ô ${title}`} className="rounded p-1 text-slate-500 hover:bg-slate-100">
              <MoreVertical className="h-4 w-4" />
            </button>
            {menuOpen && (
              <>
                <button type="button" aria-hidden="true" tabIndex={-1} className="fixed inset-0 z-10 cursor-default" onClick={() => setMenuOpen(false)} />
                <div role="menu" className="absolute right-0 z-20 mt-1 w-52 rounded-lg border border-slate-200 bg-white py-1 text-sm shadow-lg">
                  {menu.map((m) => (
                    <button key={m.label} type="button" role="menuitem" disabled={m.disabled}
                      onClick={() => { setMenuOpen(false); m.onClick(); }}
                      className={`flex w-full items-center gap-2 px-3 py-1.5 text-left hover:bg-slate-50 disabled:opacity-40 ${m.danger ? "text-rose-600" : "text-slate-700"}`}>
                      <m.icon className="h-4 w-4" /> {m.label}
                    </button>
                  ))}
                  <div className="mt-1 border-t px-3 pt-2 text-[11px] text-slate-500">Chiều rộng</div>
                  <div className="flex flex-wrap gap-1 px-3 py-1">
                    {WIDTH_OPTIONS.map((o) => (
                      <button key={o.w} type="button" onClick={() => onChange({ ...widget, w: o.w })}
                        className={`rounded border px-1.5 py-0.5 text-xs ${widget.w === o.w ? "border-indigo-500 bg-indigo-50 text-indigo-700" : "border-slate-200"}`}>{o.label}</button>
                    ))}
                  </div>
                  <div className="px-3 pt-1 text-[11px] text-slate-500">Chiều cao</div>
                  <div className="flex gap-1 px-3 py-1">
                    {HEIGHT_OPTIONS.map((o) => (
                      <button key={o.h} type="button" onClick={() => onChange({ ...widget, h: o.h })}
                        className={`rounded border px-1.5 py-0.5 text-xs ${widget.h === o.h ? "border-indigo-500 bg-indigo-50 text-indigo-700" : "border-slate-200"}`}>{o.label}</button>
                    ))}
                  </div>
                </div>
              </>
            )}
          </div>
        )}
      </header>
      {(notApplied.length > 0 || missing > 0) && !widget.collapsed && (
        <p className="mt-1 text-[11px]" style={{ color: INK.secondary }}>
          {notApplied.length > 0 && <>Không áp dụng bộ lọc: {notApplied.map((k) => FILTER_LABELS[k] || k).join(", ")}. </>}
          {missing > 0 && <>{missing} mục trong bộ lọc không còn tồn tại.</>}
        </p>
      )}
      {!widget.collapsed && <div className="mt-2 flex-1" style={{ minHeight: height }}>{body}</div>}
    </section>
  );
}

/** Căn giữa nội dung trong ô. */
function Centered({ children }) {
  return <div className="flex h-full flex-col items-center justify-center px-3 text-center text-sm" style={{ color: INK.muted }}>{children}</div>;
}
