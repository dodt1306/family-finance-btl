import React from "react";
import { ChevronDown, Search, SlidersHorizontal, X } from "lucide-react";
import { STATUS_FILTERS } from "@/utils/orderStatus";

const input =
  "w-full rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-sm outline-none focus:border-orange-400";

/**
 * Tìm kiếm, sắp xếp, bộ lọc (shop, ngày, giá) và lọc trạng thái (FR-012, US4).
 */
export default function OrderToolbar({
  query,
  onQuery,
  sortBy,
  onSortBy,
  showFilters,
  onToggleFilters,
  sellers,
  sellerFilter,
  onSellerFilter,
  dateFrom,
  onDateFrom,
  dateTo,
  onDateTo,
  minTotal,
  onMinTotal,
  maxTotal,
  onMaxTotal,
  statusFilter,
  onStatusFilter,
  statusCounts,
  activeFilterCount,
  onClear,
}) {
  return (
    <section>
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <div className="relative w-full lg:flex-1">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            value={query}
            onChange={(e) => onQuery(e.target.value)}
            placeholder="Tìm theo mã đơn, tên sản phẩm, shop..."
            className="h-10 w-full rounded-lg border border-slate-200 bg-white pl-10 pr-4 text-sm outline-none transition placeholder:text-slate-400 focus:border-orange-400"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            value={sortBy}
            onChange={(e) => onSortBy(e.target.value)}
            aria-label="Sắp xếp"
            className="h-10 rounded-lg border border-slate-200 bg-white px-3 text-sm outline-none focus:border-orange-400"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
            <option value="highest">Giá trị cao nhất</option>
            <option value="lowest">Giá trị thấp nhất</option>
          </select>

          <button
            type="button"
            onClick={onToggleFilters}
            aria-expanded={showFilters}
            className={`inline-flex h-10 items-center gap-2 rounded-lg border px-3 text-sm font-medium transition ${
              showFilters || activeFilterCount > 0
                ? "border-orange-300 bg-orange-50 text-orange-700"
                : "border-slate-200 bg-white text-slate-700 hover:bg-slate-50"
            }`}
          >
            <SlidersHorizontal className="h-4 w-4" />
            Bộ lọc
            {activeFilterCount > 0 && (
              <span className="rounded-full bg-orange-500 px-1.5 text-[11px] font-semibold text-white">{activeFilterCount}</span>
            )}
            <ChevronDown className={`h-4 w-4 transition ${showFilters ? "rotate-180" : ""}`} />
          </button>

          <button
            type="button"
            onClick={onClear}
            className="inline-flex h-10 items-center gap-1.5 rounded-lg px-3 text-sm font-medium text-slate-500 transition hover:bg-rose-50 hover:text-rose-600"
          >
            <X className="h-4 w-4" />
            Xóa lọc
          </button>
        </div>
      </div>

      <div className="mt-2 -mx-1 flex gap-1.5 overflow-x-auto px-1 pb-0.5 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden" role="tablist" aria-label="Lọc theo trạng thái">
        {STATUS_FILTERS.map((f) => {
          const active = statusFilter === f.value;
          return (
            <button
              key={f.value}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => onStatusFilter(f.value)}
              className={`inline-flex shrink-0 items-center gap-1.5 rounded-full px-3 py-1.5 text-xs font-medium transition ${
                active ? "bg-slate-900 text-white" : "bg-slate-100 text-slate-600 hover:bg-slate-200"
              }`}
            >
              {f.label}
              <span className={`rounded-full px-1.5 text-[11px] ${active ? "bg-white/20" : "bg-white text-slate-500"}`}>
                {statusCounts[f.value] ?? 0}
              </span>
            </button>
          );
        })}
      </div>

      {showFilters && (
        <div className="mt-2 grid gap-3 border-t border-slate-200 pt-3 sm:grid-cols-2 xl:grid-cols-5">
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-500">Shop</label>
            <select value={sellerFilter} onChange={(e) => onSellerFilter(e.target.value)} className={input}>
              {sellers.map((seller) => (
                <option key={seller} value={seller}>
                  {seller === "all" ? "Tất cả shop" : seller}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-500">Từ ngày</label>
            <input type="date" value={dateFrom} onChange={(e) => onDateFrom(e.target.value)} className={input} />
          </div>
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-500">Đến ngày</label>
            <input type="date" value={dateTo} onChange={(e) => onDateTo(e.target.value)} className={input} />
          </div>
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-500">Giá tối thiểu</label>
            <input
              inputMode="numeric"
              value={minTotal}
              onChange={(e) => onMinTotal(e.target.value.replace(/[^0-9]/g, ""))}
              placeholder="0"
              className={input}
            />
          </div>
          <div>
            <label className="mb-1 block text-xs font-medium text-slate-500">Giá tối đa</label>
            <input
              inputMode="numeric"
              value={maxTotal}
              onChange={(e) => onMaxTotal(e.target.value.replace(/[^0-9]/g, ""))}
              placeholder="999999999"
              className={input}
            />
          </div>
        </div>
      )}
    </section>
  );
}
