import { Search } from "lucide-react";

/**
 * Thanh công cụ: tìm kiếm, bộ lọc (children), sắp xếp, "hiện mục đã đóng". Co giãn ở 375px.
 * sortOptions: [{ value, label }].
 */
export default function Toolbar({
  query, onQuery, placeholder = "Tìm theo tên…",
  sort, onSort, sortOptions,
  showClosed, onShowClosed, closedLabel = "Hiện mục đã đóng",
  children,
}) {
  return (
    <div className="flex flex-col gap-2 rounded-2xl border border-slate-200 bg-white p-3 shadow-sm sm:flex-row sm:flex-wrap sm:items-center">
      <label className="relative flex-1 min-w-0 sm:min-w-[220px]">
        <span className="sr-only">Tìm kiếm</span>
        <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" aria-hidden="true" />
        <input
          type="search"
          value={query}
          onChange={(e) => onQuery(e.target.value)}
          placeholder={placeholder}
          className="w-full rounded-lg border border-slate-300 py-2 pl-9 pr-3 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500"
        />
      </label>
      {children}
      {sortOptions && (
        <label className="flex items-center gap-2 text-sm text-slate-600">
          <span className="shrink-0">Sắp xếp</span>
          <select value={sort} onChange={(e) => onSort(e.target.value)}
            className="min-w-0 flex-1 rounded-lg border border-slate-300 bg-white px-2 py-2 text-sm outline-none focus:ring-2 focus:ring-indigo-500">
            {sortOptions.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
          </select>
        </label>
      )}
      {onShowClosed && (
        <label className="flex items-center gap-2 text-sm text-slate-600 select-none">
          <input type="checkbox" checked={!!showClosed} onChange={(e) => onShowClosed(e.target.checked)}
            className="h-4 w-4 rounded border-slate-300 text-indigo-600 focus:ring-indigo-500" />
          {closedLabel}
        </label>
      )}
    </div>
  );
}

/** Ô chọn gọn dùng làm bộ lọc trong Toolbar. */
export function FilterSelect({ label, value, onChange, options }) {
  return (
    <label className="flex items-center gap-2 text-sm text-slate-600">
      <span className="shrink-0">{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value)}
        className="min-w-0 flex-1 rounded-lg border border-slate-300 bg-white px-2 py-2 text-sm outline-none focus:ring-2 focus:ring-indigo-500">
        {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
      </select>
    </label>
  );
}
