import React from "react";
import { CheckSquare, Square } from "lucide-react";

/**
 * Chọn / bỏ chọn tất cả trên danh sách đang lọc (US2). Đơn đã khóa luôn bị bỏ qua (FR-004).
 */
export default function OrderBulkBar({
  shownCount,
  openCount,
  lockedCount,
  selectedCount,
  hasLiability,
  saving,
  onSelectAll,
  onDeselectAll,
}) {
  let reason = null;
  if (!hasLiability) reason = "Chọn khoản nợ trước để tích đơn.";
  else if (shownCount > 0 && openCount === 0) reason = "Tất cả đơn trong danh sách đã thanh toán (đã khóa).";
  const disabled = Boolean(reason) || saving || shownCount === 0;

  return (
    <div className="flex flex-col gap-2 px-1 sm:flex-row sm:items-center sm:justify-between">
      <div className="text-sm text-slate-600">
        Hiển thị <span className="font-semibold text-slate-900">{shownCount}</span> đơn
        {hasLiability && (
          <>
            {" · "}đã gắn <span className="font-semibold text-orange-600">{selectedCount}</span>
          </>
        )}
        {lockedCount > 0 && (
          <>
            {" · "}<span className="text-emerald-700">{lockedCount} đã thanh toán</span>
          </>
        )}
        {reason && <div className="text-xs text-slate-500">{reason}</div>}
      </div>
      <div className="flex gap-2">
        <button
          type="button"
          disabled={disabled}
          onClick={onSelectAll}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 shadow-sm transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <CheckSquare className="h-3.5 w-3.5" /> Chọn tất cả
        </button>
        <button
          type="button"
          disabled={disabled}
          onClick={onDeselectAll}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 shadow-sm transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <Square className="h-3.5 w-3.5" /> Bỏ chọn tất cả
        </button>
      </div>
    </div>
  );
}
