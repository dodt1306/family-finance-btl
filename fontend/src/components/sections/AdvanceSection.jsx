import { useState } from "react";
import { formatVND } from "@/utils/money";

/** Ngày ISO sang dd/mm. */
const ddmm = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}` : "");

/** Khối tạm ứng và hoàn trả. */
export default function AdvanceSection({
  advanceAccounts = [],
  manualAdvanceRepays = [],
  totalManualAdvanceRepay = 0,
  onRepay,
  onDelete,
  onViewDetails,
  getAccountInfo,
  // 011 FR-020: { [transactionId]: { allocations: [{ description, date, amount, kind }], unallocated } }
  repaymentsByTx = {},
}) {
  const [expanded, setExpanded] = useState(() => new Set());
  const toggle = (id) => setExpanded((prev) => {
    const next = new Set(prev);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    return next;
  });
  const totalAdvance = advanceAccounts.reduce((s, a) => s + a.balance, 0);

  if (advanceAccounts.length === 0) return null;

  return (
    <div className="bg-cyan-50 rounded-xl border border-cyan-200 overflow-hidden">
      <div className="section-header border-cyan-200">
        <h2 className="font-bold text-cyan-800 flex items-center gap-2 text-sm sm:text-base">
          🔁 Công nợ nội bộ
          <span className="text-xs sm:text-sm font-normal text-cyan-600">
            (Tổng cần hoàn: {formatVND(totalAdvance)})
          </span>
        </h2>
      </div>
      <div className="p-3 sm:p-4">
        <div className="space-y-2">
          {advanceAccounts.map((account) => (
            <div key={account.id} className="flex flex-col sm:flex-row sm:justify-between sm:items-center text-sm py-1.5 gap-2">
              <span className="text-slate-700">{account.name} đã tạm ứng</span>
              <span className="flex items-center gap-2">
                <span className="text-cyan-700 font-medium">{formatVND(account.balance)}</span>
                <button
                  className="btn btn-sm bg-blue-500 text-white hover:bg-blue-600 text-xs"
                  onClick={() => onViewDetails?.(account)}
                >
                  Chi tiết
                </button>
                {account.balance < 0 && (
                  <button
                    className="btn btn-sm bg-cyan-600 text-white hover:bg-cyan-700 text-xs"
                    onClick={() => onRepay?.(account)}
                  >
                    Hoàn trả
                  </button>
                )}
              </span>
            </div>
          ))}
        </div>
        {/* Hiển thị các giao dịch hoàn trả công nợ nội bộ */}
        <div className="mt-6">
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">Giao dịch hoàn trả</span>
            <span className="font-semibold text-cyan-600">{formatVND(totalManualAdvanceRepay)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-cyan-200">
            {manualAdvanceRepays.length > 0 ? (
              manualAdvanceRepays.map((item) => {
                const allocs = repaymentsByTx[item.id]?.allocations || [];
                const isOpen = expanded.has(item.id);
                return (
                  <div key={item.id}>
                    <div className="transaction-item hover:bg-cyan-100">
                      <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                        <button
                          onClick={(e) => { e.stopPropagation(); onDelete?.(item); }}
                          className="text-slate-300 hover:text-rose-500 p-1 -ml-1"
                        >
                          ✕
                        </button>
                        <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                        <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                        <span className="text-xs text-slate-400 hidden sm:inline">
                          {getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}
                        </span>
                        {allocs.length > 0 && (
                          <button type="button" onClick={() => toggle(item.id)} aria-expanded={isOpen}
                            className="flex-shrink-0 rounded-full bg-cyan-100 px-2 py-0.5 text-[11px] font-medium text-cyan-700 hover:bg-cyan-200">
                            Hoàn {allocs.length} khoản {isOpen ? "▾" : "▸"}
                          </button>
                        )}
                      </div>
                      <span className="text-cyan-600 flex-shrink-0 ml-2 text-sm">-{formatVND(item.amount)}</span>
                    </div>
                    {isOpen && allocs.length > 0 && (
                      <ul className="mb-1 ml-7 space-y-0.5 text-xs text-slate-500">
                        {allocs.map((a) => (
                          <li key={`${a.itemType}:${a.itemId}`} className="flex justify-between gap-2">
                            <span className="truncate">
                              {ddmm(a.date)} · {a.description}
                              {a.kind === "AUTO" && <span className="ml-1 text-slate-400">(tự phân bổ)</span>}
                            </span>
                            <span className="flex-shrink-0 tabular-nums">{formatVND(a.amount)}</span>
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                );
              })
            ) : (
              <div className="text-xs text-slate-400">—</div>
            )}
          </div>
        </div>
        <div className="mt-3 pt-3 border-t border-cyan-200 flex justify-between text-sm font-semibold">
          <span className="text-cyan-800">Tổng cần hoàn</span>
          <span className="text-cyan-800">{formatVND(totalAdvance)}</span>
        </div>
      </div>
    </div>
  );
}
