import { useEffect, useState } from "react";
import { transactionApi } from "@/api/api";
import { formatVND } from "@/utils/money";

const KIND_LABEL = {
  ORIGINAL: { text: "Gốc", cls: "bg-slate-100 text-slate-700" },
  REVERSAL: { text: "Đảo", cls: "bg-rose-100 text-rose-700" },
  REPLACEMENT: { text: "Thay thế", cls: "bg-indigo-100 text-indigo-700" },
  ADJUSTMENT: { text: "Điều chỉnh", cls: "bg-amber-100 text-amber-700" },
  OPENING: { text: "Đầu kỳ", cls: "bg-emerald-100 text-emerald-700" },
};

const UNDO_LABEL = { text: "Hoàn tác điều chỉnh", cls: "bg-emerald-100 text-emerald-700" };

const TYPE_LABEL ={ INCOME: "Thu", EXPENSE: "Chi", TRANSFER: "Chuyển khoản", OPENING: "Đầu kỳ" };

/**
 * Lịch sử bút toán của một giao dịch: gốc, đảo, thay thế (sổ cái chỉ ghi thêm).
 */
export default function TransactionHistoryModal({ transaction, onClose }) {
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!transaction?.id) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    transactionApi
      .history(transaction.id)
      .then((data) => { if (!cancelled) setEntries(Array.isArray(data) ? data : []); })
      .catch((e) => { if (!cancelled) setError(e.message || "Không tải được lịch sử"); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [transaction?.id]);

  if (!transaction) return null;

  return (
    <div
      className="fixed inset-0 bg-black/40 flex items-end sm:items-center justify-center z-[60] p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="bg-white w-full sm:max-w-lg max-h-[85vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="px-4 sm:px-5 py-3 border-b flex items-center justify-between">
          <div>
            <h3 className="font-bold text-slate-800">Lịch sử giao dịch</h3>
            <p className="text-xs text-slate-500 truncate">{transaction.note || transaction.name}</p>
          </div>
          <button type="button" onClick={onClose} className="text-xl text-slate-500 hover:text-slate-800 p-1">✕</button>
        </div>

        <div className="p-4 sm:p-5 overflow-y-auto space-y-3">
          {loading && <p className="text-sm text-slate-500">Đang tải…</p>}
          {error && <p className="text-sm text-rose-600">{error}</p>}
          {!loading && !error && entries.length === 0 && (
            <p className="text-sm text-slate-500">Chưa có bút toán nào.</p>
          )}

          <ol className="relative border-l border-slate-200 ml-2 space-y-4">
            {entries.map((e) => {
              // 012: bút toán ghi lại giao dịch gốc khi hoàn tác điều chỉnh (ADJUSTMENT không đảo, trỏ về chính nó).
              const isUndo = e.kind === "ADJUSTMENT" && !e.reversesEntryId
                && e.adjustsTransactionId && e.adjustsTransactionId === e.transactionId;
              const kind = isUndo ? UNDO_LABEL : KIND_LABEL[e.kind] || { text: e.kind, cls: "bg-slate-100 text-slate-700" };
              const negative = e.kind === "REVERSAL" || (e.kind === "ADJUSTMENT" && !!e.reversesEntryId);
              return (
                <li key={e.entryId} className="ml-4">
                  <span className="absolute -left-1.5 mt-1.5 w-3 h-3 rounded-full bg-slate-300 border-2 border-white" />
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className={`text-xs font-medium px-2 py-0.5 rounded-full ${kind.cls}`}>{kind.text}</span>
                    <span className="text-xs text-slate-500">v{e.version ?? "-"} · tháng {e.closingMonth}</span>
                  </div>
                  <div className="mt-1 flex items-baseline justify-between gap-3">
                    <span className="text-sm text-slate-700">{TYPE_LABEL[e.type] || e.type}{e.note ? ` · ${e.note}` : ""}</span>
                    <span className={`text-sm font-semibold ${negative ? "text-rose-600" : "text-slate-800"}`}>
                      {negative ? "−" : ""}{formatVND(e.amount)}
                    </span>
                  </div>
                  {e.reason && <p className="text-xs text-amber-700 mt-0.5">Lý do: {e.reason}</p>}
                  <p className="text-[11px] text-slate-400 mt-0.5">
                    {e.createdAt ? new Date(e.createdAt).toLocaleString("vi-VN") : ""}
                    {" · "}
                    {e.createdByName || (e.createdBy ? "Người dùng khác" : "Hệ thống")}
                  </p>
                </li>
              );
            })}
          </ol>
        </div>
      </div>
    </div>
  );
}
