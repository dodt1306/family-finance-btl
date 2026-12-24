import { formatVND } from "@/utils/money";

const TYPE_LABEL = { INCOME: "Thu", EXPENSE: "Chi", TRANSFER: "Chuyển" };

/** YYYY-MM sang mm/yyyy. */
export const monthLabel = (m) => (m ? `${m.slice(5, 7)}/${m.slice(0, 4)}` : "");

/**
 * "Điều chỉnh kỳ trước" (US4 AS2): tác động lên tiền có thể chi của các điều chỉnh ghi vào tháng này,
 * tách riêng khỏi thu/chi phát sinh trong tháng. 012: liệt kê từng điều chỉnh đang hiệu lực (kể cả điều chỉnh
 * chỉ hủy giao dịch gốc) kèm nút hoàn tác khi các tháng liên quan còn mở.
 */
export default function PriorPeriodAdjustmentSection({
  adjustmentNet = 0,
  adjustments = [],
  adjustmentTransactions = [],
  onShowHistory,
  onUndo,
}) {
  // Giao dịch thay thế không thuộc điều chỉnh nào đang hiệu lực ở danh sách trên (chỉ xem lịch sử).
  const covered = new Set(adjustments.map((a) => a.replacementId).filter(Boolean));
  const others = adjustmentTransactions.filter((t) => !covered.has(t.id));
  if (!adjustmentNet && adjustments.length === 0 && others.length === 0) return null;

  return (
    <div className="bg-amber-50 rounded-xl border border-amber-200 overflow-hidden">
      <div className="section-header border-amber-200 flex items-center justify-between">
        <h2 className="font-bold text-amber-800 text-sm sm:text-base">🧾 Điều chỉnh kỳ trước</h2>
        <span className={`text-sm font-semibold ${adjustmentNet < 0 ? "text-rose-700" : "text-emerald-700"}`}>
          {adjustmentNet > 0 ? "+" : ""}{formatVND(adjustmentNet)}
        </span>
      </div>
      <div className="p-3 sm:p-4 space-y-2">
        <p className="text-xs text-amber-700">
          Sửa sai cho giao dịch của tháng đã chốt; bản chốt cũ giữ nguyên. Số này đã tính vào tiền có thể chi của tháng.
        </p>

        {adjustments.length > 0 && (
          <ul className="divide-y divide-amber-200/70">
            {adjustments.map((a) => (
              <li key={a.originalId} className="py-2 flex flex-col sm:flex-row sm:items-center gap-2">
                <div className="flex-1 min-w-0">
                  <div className="flex items-baseline gap-2 flex-wrap text-sm text-slate-700">
                    <span className="text-xs text-slate-500">Tháng {monthLabel(a.originalMonth)}</span>
                    <span className="truncate">{TYPE_LABEL[a.type] || a.type} · {a.note || "—"}</span>
                  </div>
                  <div className="text-sm">
                    <span className="line-through text-slate-400">{formatVND(a.amount)}</span>
                    <span className="mx-1 text-slate-400">→</span>
                    {a.replacementId ? (
                      <span className="font-semibold text-slate-800">
                        {formatVND(a.replacementAmount)}
                        {a.replacementMonth && a.replacementMonth !== a.adjustmentMonth && (
                          <span className="ml-1 text-xs font-normal text-slate-500">(tháng {monthLabel(a.replacementMonth)})</span>
                        )}
                      </span>
                    ) : (
                      <span className="font-semibold text-rose-700">Đã hủy</span>
                    )}
                  </div>
                  <p className="text-xs text-amber-800 truncate">
                    Lý do: {a.reason || "—"}
                    {a.adjustedByName && <span className="text-slate-500"> · {a.adjustedByName}</span>}
                  </p>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => onShowHistory?.({ id: a.originalId, note: a.note })}
                    className="text-xs px-2 py-1 rounded border border-amber-300 text-indigo-700 hover:bg-amber-100"
                    title="Lịch sử bút toán của giao dịch gốc"
                  >
                    🕘 Lịch sử
                  </button>
                  {a.undoable ? (
                    <button
                      type="button"
                      onClick={() => onUndo?.(a)}
                      className="text-xs px-2 py-1 rounded bg-white border border-rose-300 text-rose-700 hover:bg-rose-50"
                    >
                      ↩ Hoàn tác
                    </button>
                  ) : (
                    <span className="text-xs text-slate-500" title="Tháng ghi điều chỉnh đã chốt">🔒 Không hoàn tác được</span>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}

        {others.map((item) => (
          <button
            type="button"
            key={item.id}
            onClick={() => onShowHistory?.(item)}
            className="w-full flex items-center gap-2 py-1.5 px-1 rounded hover:bg-amber-100 text-left"
          >
            <span className="text-xs text-slate-400 hidden sm:inline">{item.date}</span>
            <span className="text-sm text-slate-700 truncate flex-1">{item.name || "—"}</span>
            <span className="text-sm text-slate-700">{formatVND(item.amount)}</span>
            <span className="text-xs text-indigo-600">🕘</span>
          </button>
        ))}
      </div>
    </div>
  );
}
