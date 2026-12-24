import { useState } from "react";
import { formatVND } from "@/utils/money";

/** Khối nộp lương vào quỹ chung. */
export default function SalaryAllocationSection({
  salaryAllocations = [],
  manualSalaryContributions = [],
  totalSalaryContributed = 0,
  onContribute,
  onDelete,
  getAccountInfo,
}) {
  const [expandedSalary, setExpandedSalary] = useState(null);

  if (salaryAllocations.length === 0) return null;

  return (
    <div className="bg-violet-50 rounded-xl border border-violet-200 overflow-hidden">
      <div className="section-header border-violet-200">
        <h2 className="font-bold text-violet-800 flex items-center gap-2 text-sm sm:text-base">
          💼 Phân bổ lương
          <span className="text-xs sm:text-sm font-normal text-violet-600">
            (Đã nộp quỹ: {formatVND(totalSalaryContributed)})
          </span>
        </h2>
      </div>
      <div className="grid md:grid-cols-2 divide-y md:divide-y-0 md:divide-x divide-violet-200">
        {salaryAllocations.map((allocation) => (
          <div key={allocation.account.id} className="p-3 sm:p-4">
            {/* Header */}
            <div className="flex items-center justify-between mb-3">
              <span className="font-medium text-violet-800 text-sm sm:text-base">
                {allocation.account.ownerType === "HUSBAND" ? "👨" : "👩"} {allocation.account.name}
              </span>
            </div>

            {/* Chi tiết phân bổ */}
            <div className="space-y-2 text-sm">
              <div className="space-y-1.5">
                <div className="flex items-center">
                  <span className="text-slate-600 flex-1">Nhận lương:</span>
                  <span className="text-emerald-600 font-medium text-right min-w-[70px]">+{formatVND(allocation.totalIncome)}</span>
                </div>
                <div className="flex items-center">
                  <button
                    onClick={() => setExpandedSalary(expandedSalary === allocation.account.id ? null : allocation.account.id)}
                    className="flex-1 flex items-center hover:bg-violet-100 -mx-2 px-2 py-1.5 rounded transition-colors touch-target"
                    style={{ display: 'flex' }}
                  >
                    <span className="text-slate-600 flex items-center gap-1 flex-1 text-sm">
                      <span className="text-xs">{expandedSalary === allocation.account.id ? "▼" : "▶"}</span>
                      Chi từ lương ({allocation.expenses.length}):
                    </span>
                  </button>
                  <span className="text-rose-600 font-medium text-right min-w-[70px]">−{formatVND(allocation.totalExpense)}</span>
                </div>
                {/* Expanded: hiện chi tiết */}
                {expandedSalary === allocation.account.id && allocation.expenses.length > 0 && (
                  <div className="mt-2 ml-4 space-y-1.5 border-l-2 border-rose-200 pl-3">
                    {allocation.expenses.map((exp) => (
                      <div key={exp.id} className="flex text-xs text-slate-500 py-0.5">
                        <span className="truncate flex-1">{exp.note || exp.name}</span>
                        <span className="text-rose-500 flex-shrink-0 ml-2 text-right min-w-[70px]">−{formatVND(exp.amount)}</span>
                      </div>
                    ))}
                  </div>
                )}
                <div className="border-t border-violet-200 pt-2 flex items-center">
                  <span className="text-slate-700 font-medium flex-1">Còn lại:</span>
                  <span className="text-violet-700 font-semibold text-right min-w-[70px]">{formatVND(allocation.remaining)}</span>
                </div>
              </div>
            </div>

            {/* Trạng thái nộp quỹ */}
            <div className="mt-3 pt-3 border-t border-violet-200 space-y-2">
              {allocation.totalTransferred > 0 && (
                <div className="flex justify-between text-sm">
                  <span className="text-emerald-600">✓ Đã nộp quỹ:</span>
                  <span className="text-emerald-600 font-medium">{formatVND(allocation.totalTransferred)}</span>
                </div>
              )}
              
              {allocation.unallocated > 0 ? (
                <>
                  <div className="flex justify-between text-sm">
                    <span className="text-amber-600">⚠️ Chưa nộp:</span>
                    <span className="text-amber-600 font-medium">{formatVND(allocation.unallocated)}</span>
                  </div>
                  <button
                    onClick={() => onContribute?.(allocation.account.id, allocation.unallocated)}
                    className="btn w-full mt-2 py-2.5 text-sm bg-violet-600 text-white hover:bg-violet-700"
                  >
                    📤 Nộp {formatVND(allocation.unallocated)} về quỹ
                  </button>
                </>
              ) : allocation.totalIncome > 0 ? (
                <div className="text-sm text-emerald-600 font-medium">
                  ✅ Đã phân bổ hết
                </div>
              ) : (
                <div className="text-sm text-slate-400">
                  💤 Chưa có lương tháng này
                </div>
              )}
            </div>
          </div>
        ))}
      </div>

      {/* Nộp lương về quỹ chung */}
      <div className="p-3 sm:p-4 border-t border-violet-200">
        <h3 className="font-bold text-violet-700 mb-2 text-sm">💼 Nộp lương về quỹ chung</h3>
        <div className="space-y-1">
          {manualSalaryContributions.length > 0 ? (
            manualSalaryContributions.map((item) => (
              <div key={item.id} className="transaction-item hover:bg-violet-100">
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button 
                    onClick={(e) => { e.stopPropagation(); onDelete?.(item); }} 
                    className="text-slate-300 hover:text-rose-500 -ml-1"
                  >
                    ✕
                  </button>
                  <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">
                    {getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}
                  </span>
                </div>
                <span className="text-violet-600 flex-shrink-0 ml-2 text-sm">{formatVND(item.amount)}</span>
              </div>
            ))
          ) : (
            <div className="text-xs text-slate-400">—</div>
          )}
        </div>
      </div>
    </div>
  );
}
