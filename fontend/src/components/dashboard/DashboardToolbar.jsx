import { useState } from "react";
import { CalendarRange, History, LayoutGrid, Pencil, Plus, RotateCcw, Save, X, Filter, Palette, Sparkles } from "lucide-react";
import {
  ACCOUNT_TYPE_OPTIONS, OWNER_OPTIONS, RANGE_PRESETS, rangeLabel, thisMonth, shiftMonth, validateRange,
} from "@/constants/chartCatalog";
import { PALETTES } from "@/constants/chartPalettes";
import HideAmountsToggle from "./HideAmountsToggle";
import { refName } from "@/utils/userRef";

const btn = "inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-sm";
const neutral = `${btn} border-slate-300 bg-white text-slate-700 hover:bg-slate-50`;

/**
 * Thanh công cụ trang Biểu đồ:
 * - thẻ trang (US8), bộ chọn thời gian chung (FR-012–014, chỉ trong phiên), bộ lọc chung của trang (FR-024),
 *   "Ẩn số tiền" (FR-025);
 * - nút Tùy chỉnh; trong chế độ chỉnh: Thêm biểu đồ, Tự tạo, Trang, Bảng màu, Lịch sử, Khôi phục mặc định, Lưu, Hủy.
 */
export default function DashboardToolbar({
  pages, activePageId, onSelectPage, editing, isDirty, saving, meta,
  onStartEdit, onSave, onCancel, onAdd, onBuild, onManagePages, onOpenHistory, onResetDefault,
  palette, onPaletteChange, globalRange, onGlobalRange, pageFilters, onPageFilters, accounts,
  hideAmounts, onHideAmounts, preview, onExitPreview,
}) {
  const [customOpen, setCustomOpen] = useState(false);
  const now = thisMonth();
  const [from, setFrom] = useState(shiftMonth(now, -11));
  const [to, setTo] = useState(now);
  const [rangeError, setRangeError] = useState(null);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const activeFilterCount = Object.values(pageFilters || {}).filter((v) => v?.length).length;

  const applyCustom = () => {
    const err = validateRange(from, to, "MONTH");
    setRangeError(err);
    if (!err) {
      onGlobalRange({ from, to });
      setCustomOpen(false);
    }
  };

  const setFilter = (key, value) => onPageFilters({ ...pageFilters, [key]: value ? [value] : [] });

  return (
    <div className="space-y-2">
      {/* Thẻ trang */}
      <div className="flex items-center gap-1 overflow-x-auto pb-1" role="tablist" aria-label="Trang dashboard">
        {pages.map((p) => (
          <button key={p.id} type="button" role="tab" aria-selected={p.id === activePageId} onClick={() => onSelectPage(p.id)}
            className={`shrink-0 rounded-lg px-3 py-1.5 text-sm font-medium ${p.id === activePageId ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-200"}`}>
            {p.name}
          </button>
        ))}
        {editing && (
          <button type="button" onClick={onManagePages} className="shrink-0 rounded-lg px-2 py-1.5 text-sm text-indigo-600 hover:bg-indigo-50">
            <LayoutGrid className="mr-1 inline h-4 w-4" />Quản lý trang
          </button>
        )}
      </div>

      {preview && (
        <div className="flex items-center justify-between gap-2 rounded-lg bg-indigo-50 px-3 py-2 text-sm text-indigo-800">
          <span>Đang xem trước một phiên bản cũ (chưa khôi phục).</span>
          <button type="button" onClick={onExitPreview} className="font-semibold underline">Thoát xem trước</button>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2">
        {/* Bộ chọn thời gian chung */}
        <div className="flex items-center gap-1">
          <CalendarRange className="h-4 w-4 text-slate-400" aria-hidden="true" />
          <label className="sr-only" htmlFor="global-range">Khoảng thời gian chung</label>
          <select id="global-range" className="rounded-lg border border-slate-300 bg-white px-2 py-1.5 text-sm"
            value={globalRange ? (globalRange.preset || "custom") : ""}
            onChange={(e) => {
              const v = e.target.value;
              if (v === "") onGlobalRange(null);
              else if (v === "custom") setCustomOpen(true);
              else { onGlobalRange({ preset: v }); setCustomOpen(false); }
            }}>
            <option value="">Khoảng mặc định của từng biểu đồ</option>
            {RANGE_PRESETS.map((p) => <option key={p.key} value={p.key}>{p.label}</option>)}
            <option value="custom">{globalRange?.from ? rangeLabel(globalRange) : "Từ tháng – đến tháng…"}</option>
          </select>
          {globalRange && (
            <button type="button" onClick={() => { onGlobalRange(null); setCustomOpen(false); }}
              className="rounded-lg px-2 py-1.5 text-xs text-indigo-600 hover:bg-indigo-50">Về mặc định</button>
          )}
        </div>
        {customOpen && (
          <div className="flex flex-wrap items-center gap-1 rounded-lg border border-slate-200 bg-white px-2 py-1">
            <label className="text-xs text-slate-500" htmlFor="range-from">Từ</label>
            <input id="range-from" type="month" value={from} onChange={(e) => setFrom(e.target.value)} className="rounded border border-slate-300 px-1 py-0.5 text-sm" />
            <label className="text-xs text-slate-500" htmlFor="range-to">đến</label>
            <input id="range-to" type="month" value={to} onChange={(e) => setTo(e.target.value)} className="rounded border border-slate-300 px-1 py-0.5 text-sm" />
            <button type="button" onClick={applyCustom} className="rounded bg-indigo-600 px-2 py-0.5 text-xs font-medium text-white">Áp dụng</button>
            <button type="button" onClick={() => { setCustomOpen(false); setRangeError(null); }} className="rounded px-1 text-xs text-slate-500">Đóng</button>
            {rangeError && <span role="alert" className="w-full text-xs text-rose-600">{rangeError}</span>}
          </div>
        )}

        <button type="button" onClick={() => setFiltersOpen((v) => !v)} aria-expanded={filtersOpen}
          className={activeFilterCount ? `${btn} border-indigo-300 bg-indigo-50 text-indigo-700` : neutral}>
          <Filter className="h-4 w-4" /> Bộ lọc{activeFilterCount ? ` (${activeFilterCount})` : ""}
        </button>
        <HideAmountsToggle hide={hideAmounts} onChange={onHideAmounts} />

        <div className="ml-auto flex flex-wrap items-center gap-2">
          {!editing && !preview && (
            <>
              {meta?.updatedBy?.name && (
                <span className="hidden text-xs text-slate-500 md:inline">
                  Cập nhật bởi {refName(meta.updatedBy)} lúc {new Date(meta.updatedAt).toLocaleString("vi-VN")}
                </span>
              )}
              <button type="button" onClick={onOpenHistory} className={neutral}><History className="h-4 w-4" /><span className="hidden sm:inline">Lịch sử</span></button>
              <button type="button" onClick={onStartEdit} className={`${btn} border-indigo-600 bg-indigo-600 text-white hover:bg-indigo-700`}>
                <Pencil className="h-4 w-4" /> Tùy chỉnh
              </button>
            </>
          )}
          {editing && (
            <>
              <button type="button" onClick={onAdd} className={neutral}><Plus className="h-4 w-4" /> Thêm biểu đồ</button>
              <button type="button" onClick={onBuild} className={neutral}><Sparkles className="h-4 w-4" /> Tự tạo</button>
              <label className={`${neutral} cursor-pointer`}>
                <Palette className="h-4 w-4" aria-hidden="true" />
                <span className="sr-only">Bảng màu</span>
                <select value={palette} onChange={(e) => onPaletteChange(e.target.value)} className="bg-transparent text-sm outline-none">
                  {Object.entries(PALETTES).map(([k, p]) => <option key={k} value={k}>{p.label}</option>)}
                </select>
              </label>
              <button type="button" onClick={onResetDefault} className={neutral}><RotateCcw className="h-4 w-4" /><span className="hidden sm:inline">Khôi phục mặc định</span></button>
              <button type="button" onClick={onCancel} disabled={saving} className={neutral}><X className="h-4 w-4" /> Hủy</button>
              <button type="button" onClick={onSave} disabled={saving || !isDirty}
                className={`${btn} border-emerald-600 bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50`}>
                <Save className="h-4 w-4" /> {saving ? "Đang lưu…" : "Lưu"}
              </button>
            </>
          )}
        </div>
      </div>

      {filtersOpen && (
        <div className="flex flex-wrap items-end gap-2 rounded-lg border border-slate-200 bg-white p-2 text-sm">
          <p className="w-full text-xs text-slate-500">Bộ lọc chung áp cho mọi biểu đồ trên trang này, chỉ trong lần xem này (không lưu cho gia đình).</p>
          <label className="flex flex-col text-xs text-slate-500">Người chi
            <select value={pageFilters.owner?.[0] || ""} onChange={(e) => setFilter("owner", e.target.value)}
              className="mt-0.5 rounded border border-slate-300 bg-white px-2 py-1 text-sm text-slate-800">
              <option value="">Tất cả</option>
              {OWNER_OPTIONS.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <label className="flex flex-col text-xs text-slate-500">Loại tài khoản
            <select value={pageFilters.accountTypes?.[0] || ""} onChange={(e) => setFilter("accountTypes", e.target.value)}
              className="mt-0.5 rounded border border-slate-300 bg-white px-2 py-1 text-sm text-slate-800">
              <option value="">Tất cả</option>
              {ACCOUNT_TYPE_OPTIONS.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <label className="flex flex-col text-xs text-slate-500">Tài khoản
            <select value={pageFilters.accountIds?.[0] || ""} onChange={(e) => setFilter("accountIds", e.target.value)}
              className="mt-0.5 rounded border border-slate-300 bg-white px-2 py-1 text-sm text-slate-800">
              <option value="">Tất cả</option>
              {(accounts || []).map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
            </select>
          </label>
          {activeFilterCount > 0 && (
            <button type="button" onClick={() => onPageFilters({})} className="rounded px-2 py-1 text-xs text-indigo-600 hover:bg-indigo-50">Bỏ lọc</button>
          )}
        </div>
      )}
    </div>
  );
}
