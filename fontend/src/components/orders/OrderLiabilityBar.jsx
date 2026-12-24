import React from "react";
import { CheckCircle2, History, Loader2, Zap } from "lucide-react";
import { money } from "@/utils/orderFormat";

/**
 * Khu khoản nợ (FR-010): chọn khoản nợ, số nợ còn lại, lịch sử, công tắc "Tự động", trạng thái lưu.
 * Một hàng gọn, không khung; mọi phần căn giữa theo chiều dọc.
 */
export default function OrderLiabilityBar({
  liabilities,
  selectedLiabilityId,
  onSelectLiability,
  onShowHistory,
  autoEnabled,
  autoToggling,
  onToggleAuto,
  // 009: false khi gia đình chưa có cấu hình tự gắn → công tắc thành nút "Chưa thiết lập" mở Cài đặt.
  autoConfigured = true,
  saving,
  savedAt,
}) {
  const selected = liabilities.find((l) => String(l.id) === String(selectedLiabilityId));

  return (
    <section className="flex flex-col gap-3 sm:flex-row sm:items-center sm:gap-6">
      <div className="flex min-w-0 items-center gap-3 sm:gap-6">
        <div className="min-w-0 flex-1 sm:w-64 sm:flex-none">
          <label htmlFor="order-liability" className="mb-1 block text-xs font-medium text-slate-500">
            Khoản nợ
          </label>
          <select
            id="order-liability"
            value={selectedLiabilityId}
            onChange={(e) => onSelectLiability(e.target.value)}
            className="h-10 w-full rounded-lg border border-slate-200 bg-white px-3 text-sm font-medium text-slate-800 outline-none transition focus:border-orange-400"
          >
            <option value="">-- Chọn khoản nợ --</option>
            {liabilities.map((l) => (
              <option key={l.id} value={l.id}>
                {l.name || l.id}
              </option>
            ))}
          </select>
        </div>

        <div className="shrink-0">
          <div className="mb-1 flex items-center gap-2 text-xs font-medium text-slate-500">
            Còn nợ
            {selected && (
              <button
                type="button"
                onClick={onShowHistory}
                title="Lịch sử khoản nợ"
                className="inline-flex items-center gap-0.5 text-indigo-600 hover:underline"
              >
                <History className="h-3.5 w-3.5" />
                <span className="hidden sm:inline">Lịch sử</span>
              </button>
            )}
          </div>
          <div className="flex h-10 items-center text-xl font-bold tracking-tight text-slate-900">
            {selected ? money(selected.remainingAmount) : "—"}
          </div>
        </div>
      </div>

      <div className="flex items-center justify-between gap-3 sm:ml-auto sm:justify-end sm:self-end">
        {autoConfigured ? (
          <button
            type="button"
            role="switch"
            aria-checked={autoEnabled}
            disabled={autoToggling}
            onClick={onToggleAuto}
            title="Tự gắn đơn mới lấy từ email vào khoản nợ"
            className="inline-flex h-10 items-center gap-2 rounded-lg px-2 text-sm text-slate-700 transition hover:bg-slate-200/60 disabled:opacity-60"
          >
            <span className={`relative inline-flex h-5 w-9 items-center rounded-full transition ${autoEnabled ? "bg-orange-500" : "bg-slate-300"}`}>
              <span className={`inline-block h-4 w-4 transform rounded-full bg-white shadow transition ${autoEnabled ? "translate-x-4" : "translate-x-0.5"}`} />
            </span>
            <Zap className="h-4 w-4 text-orange-500" /> Tự động
          </button>
        ) : (
          <button
            type="button"
            onClick={onToggleAuto}
            title="Thiết lập tự gắn đơn mới từ email vào khoản nợ trong Cài đặt"
            className="inline-flex h-10 items-center gap-2 rounded-lg px-2 text-sm text-slate-500 transition hover:bg-slate-200/60"
          >
            <Zap className="h-4 w-4 text-slate-400" /> Tự động: chưa thiết lập
          </button>
        )}

        <span className="inline-flex items-center gap-1.5 text-xs text-slate-500" aria-live="polite">
          {saving ? (
            <>
              <Loader2 className="h-3.5 w-3.5 animate-spin" /> Đang lưu…
            </>
          ) : savedAt ? (
            <>
              <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500" /> Đã lưu
            </>
          ) : (
            "Tích / bỏ tích lưu ngay"
          )}
        </span>
      </div>
    </section>
  );
}
