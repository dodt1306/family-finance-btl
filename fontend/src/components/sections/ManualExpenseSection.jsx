import { formatVND } from "@/utils/money";

const TX_INTENT = {
  EXPENSE: "EXPENSE",
  ALLOCATE_FUND: "ALLOCATE_FUND",
  PAY_DEBT: "PAY_DEBT",
  SAVE_MONEY: "SAVE_MONEY",
};

/** Khối chi phát sinh trong tháng. */
export default function ManualExpenseSection({
  manualExpenses = [],
  manualFundAllocations = [],
  manualDebtPayments = [],
  manualSavingsTransfers = [],
  totalManualExpense = 0,
  totalManualFund = 0,
  totalManualDebt = 0,
  totalManualSavings = 0,
  onAdd,
  onEdit,
  onDelete,
  getAccountInfo,
}) {
  const totalManual = totalManualExpense + totalManualFund + totalManualDebt + totalManualSavings;

  return (
    <div className="bg-indigo-50 rounded-xl border border-indigo-200 overflow-hidden">
      <div className="section-header border-indigo-200">
        <h2 className="font-bold text-indigo-800 flex items-center gap-2 text-sm sm:text-base">
          ✏️ Chi phát sinh
          <span className="text-xs sm:text-sm font-normal text-indigo-600">({formatVND(totalManual)})</span>
        </h2>
        {/* Desktop buttons */}
        <div className="hidden sm:flex gap-1">
          <button onClick={() => onAdd?.(TX_INTENT.EXPENSE)} className="btn btn-sm bg-rose-100 text-rose-700 hover:bg-rose-200 text-xs">+ Chi tiêu</button>
          <button onClick={() => onAdd?.(TX_INTENT.ALLOCATE_FUND)} className="btn btn-sm bg-purple-100 text-purple-700 hover:bg-purple-200 text-xs">+ Quỹ</button>
          <button onClick={() => onAdd?.(TX_INTENT.PAY_DEBT)} className="btn btn-sm bg-orange-100 text-orange-700 hover:bg-orange-200 text-xs">+ Nợ</button>
          <button onClick={() => onAdd?.(TX_INTENT.SAVE_MONEY)} className="btn btn-sm bg-blue-100 text-blue-700 hover:bg-blue-200 text-xs">+ TK</button>
        </div>
        {/* Mobile buttons */}
        <div className="sm:hidden flex gap-1.5 overflow-x-auto no-scrollbar -mx-1 px-1">
          <button onClick={() => onAdd?.(TX_INTENT.EXPENSE)} className="btn btn-sm bg-rose-100 text-rose-700 hover:bg-rose-200 text-xs whitespace-nowrap">+ Chi tiêu</button>
          <button onClick={() => onAdd?.(TX_INTENT.ALLOCATE_FUND)} className="btn btn-sm bg-purple-100 text-purple-700 hover:bg-purple-200 text-xs whitespace-nowrap">+ Quỹ</button>
          <button onClick={() => onAdd?.(TX_INTENT.PAY_DEBT)} className="btn btn-sm bg-orange-100 text-orange-700 hover:bg-orange-200 text-xs whitespace-nowrap">+ Nợ</button>
          <button onClick={() => onAdd?.(TX_INTENT.SAVE_MONEY)} className="btn btn-sm bg-blue-100 text-blue-700 hover:bg-blue-200 text-xs whitespace-nowrap">+ TK</button>
        </div>
      </div>
      <div className="p-3 sm:p-4 space-y-4">
        {/* Chi tiêu */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">💸 Chi tiêu</span>
            <span className="font-semibold text-rose-600">{formatVND(totalManualExpense)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-rose-200">
            {manualExpenses.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-indigo-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.EXPENSE, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.EXPENSE, item); }} className="text-slate-300 hover:text-rose-500  -ml-1">✕</button>
                  <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">{getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}</span>
                </div>
                <span className="text-rose-600 flex-shrink-0 ml-2 text-sm">-{formatVND(item.amount)}</span>
              </div>
            ))}
            {manualExpenses.length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
        {/* Trích quỹ */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">📦 Trích quỹ</span>
            <span className="font-semibold text-purple-600">{formatVND(totalManualFund)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-purple-200">
            {manualFundAllocations.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-indigo-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.ALLOCATE_FUND, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.ALLOCATE_FUND, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">{getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}</span>
                </div>
                <span className="text-purple-600 flex-shrink-0 ml-2 text-sm">{formatVND(item.amount)}</span>
              </div>
            ))}
            {manualFundAllocations.length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
        {/* Trả nợ */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">💳 Trả nợ</span>
            <span className="font-semibold text-orange-600">{formatVND(totalManualDebt)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-orange-200">
            {manualDebtPayments.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-indigo-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.PAY_DEBT, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.PAY_DEBT, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">{getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}</span>
                </div>
                <span className="text-orange-600 flex-shrink-0 ml-2 text-sm">-{formatVND(item.amount)}</span>
              </div>
            ))}
            {manualDebtPayments.length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
        {/* Tiết kiệm */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">🏦 Tiết kiệm</span>
            <span className="font-semibold text-blue-600">{formatVND(totalManualSavings)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-blue-200">
            {manualSavingsTransfers.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-indigo-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.SAVE_MONEY, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.SAVE_MONEY, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="text-slate-400 text-xs hidden sm:inline">{item.date}</span>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name || "—"}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">{getAccountInfo?.(item.fromAccount || item.toAccount)?.name || ""}</span>
                </div>
                <span className="text-blue-600 flex-shrink-0 ml-2 text-sm">{formatVND(item.amount)}</span>
              </div>
            ))}
            {manualSavingsTransfers.length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
      </div>
    </div>
  );
}
