import { formatVND } from "@/utils/money";
import PendingSuggestionRow from "./PendingSuggestionRow";

const TX_INTENT = {
  EXPENSE: "EXPENSE",
  ALLOCATE_FUND: "ALLOCATE_FUND",
  PAY_DEBT: "PAY_DEBT",
};

/** Khối chi cố định trong tháng. */
export default function FixedExpenseSection({
  recurringExpenses = [],
  recurringFundAllocations = [],
  recurringDebtPayments = [],
  totalRecurringExpense = 0,
  totalRecurringFund = 0,
  totalRecurringDebt = 0,
  onAdd,
  onEdit,
  onDelete,
  getAccountInfo,
  pendingSuggestions = [],
  onAcceptSuggestion,
  onEditSuggestion,
  describeTarget,
  isSuggestionBusy,
}) {
  // 005 FR-021: gợi ý đang chờ hiển thị mờ, không cộng vào tổng.
  const pending = (kind) => pendingSuggestions.filter((s) => s.kind === kind);
  const pendingRows = (kind, cls) => pending(kind).map((s) => (
    <PendingSuggestionRow key={`${s.recurringItemId}|${s.month}`} suggestion={s}
      sign={kind === "FUND" ? "" : "-"} amountCls={cls} describeTarget={describeTarget}
      busy={isSuggestionBusy?.(s)} onAccept={onAcceptSuggestion} onEdit={onEditSuggestion} />
  ));
  const totalRecurring = totalRecurringExpense + totalRecurringFund + totalRecurringDebt;

  return (
    <div className="bg-amber-50 rounded-xl border border-amber-200 overflow-hidden">
      <div className="section-header border-amber-200">
        <h2 className="font-bold text-amber-800 flex items-center gap-2 text-sm sm:text-base">
          📌 Chi cố định hàng tháng
          <span className="text-xs sm:text-sm font-normal text-amber-600">({formatVND(totalRecurring)})</span>
        </h2>
        {/* Desktop buttons */}
        <div className="hidden sm:flex gap-1">
          <button onClick={() => onAdd?.(TX_INTENT.EXPENSE)} className="btn btn-sm bg-rose-100 text-rose-700 hover:bg-rose-200 text-xs">+ Chi tiêu</button>
          <button onClick={() => onAdd?.(TX_INTENT.ALLOCATE_FUND)} className="btn btn-sm bg-purple-100 text-purple-700 hover:bg-purple-200 text-xs">+ Quỹ</button>
          <button onClick={() => onAdd?.(TX_INTENT.PAY_DEBT)} className="btn btn-sm bg-orange-100 text-orange-700 hover:bg-orange-200 text-xs">+ Nợ</button>
        </div>
        {/* Mobile buttons */}
        <div className="sm:hidden flex gap-1.5 overflow-x-auto no-scrollbar -mx-1 px-1">
          <button onClick={() => onAdd?.(TX_INTENT.EXPENSE)} className="btn btn-sm bg-rose-100 text-rose-700 hover:bg-rose-200 text-xs whitespace-nowrap">+ Chi tiêu</button>
          <button onClick={() => onAdd?.(TX_INTENT.ALLOCATE_FUND)} className="btn btn-sm bg-purple-100 text-purple-700 hover:bg-purple-200 text-xs whitespace-nowrap">+ Quỹ</button>
          <button onClick={() => onAdd?.(TX_INTENT.PAY_DEBT)} className="btn btn-sm bg-orange-100 text-orange-700 hover:bg-orange-200 text-xs whitespace-nowrap">+ Nợ</button>
        </div>
      </div>
      <div className="p-3 sm:p-4 space-y-4">
        {/* Chi tiêu */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">💸 Chi tiêu</span>
            <span className="font-semibold text-rose-600">{formatVND(totalRecurringExpense)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-rose-200">
            {recurringExpenses.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-amber-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.EXPENSE, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.EXPENSE, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name}</span>
                  <span className="text-xs text-slate-400 hidden sm:inline">
                    {getAccountInfo?.(item.fromAccount)?.name || ""}
                  </span>
                </div>
                <span className="text-rose-600 flex-shrink-0 ml-2 text-sm">-{formatVND(item.amount)}</span>
              </div>
            ))}
            {pendingRows("EXPENSE", "text-rose-600")}
            {recurringExpenses.length === 0 && pending("EXPENSE").length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
        {/* Trích quỹ */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">📦 Trích quỹ</span>
            <span className="font-semibold text-purple-600">{formatVND(totalRecurringFund)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-purple-200">
            {recurringFundAllocations.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-amber-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.ALLOCATE_FUND, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.ALLOCATE_FUND, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name}</span>
                </div>
                <span className="text-purple-600 flex-shrink-0 ml-2 text-sm">{formatVND(item.amount)}</span>
              </div>
            ))}
            {pendingRows("FUND", "text-purple-600")}
            {recurringFundAllocations.length === 0 && pending("FUND").length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
        {/* Trả nợ */}
        <div>
          <div className="flex items-center justify-between text-sm mb-2">
            <span className="text-slate-600 font-medium">💳 Trả nợ</span>
            <span className="font-semibold text-orange-600">{formatVND(totalRecurringDebt)}</span>
          </div>
          <div className="space-y-1 pl-4 sm:pl-5 border-l-2 border-orange-200">
            {recurringDebtPayments.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-amber-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(TX_INTENT.PAY_DEBT, item)}>
                <div className="flex items-center gap-1.5 sm:gap-2 min-w-0 flex-1">
                  <button onClick={(e) => { e.stopPropagation(); onDelete?.(TX_INTENT.PAY_DEBT, item); }} className="text-slate-300 hover:text-rose-500 -ml-1">✕</button>
                  <span className="truncate text-sm text-slate-600">{item.note || item.name}</span>
                </div>
                <span className="text-orange-600 flex-shrink-0 ml-2 text-sm">-{formatVND(item.amount)}</span>
              </div>
            ))}
            {pendingRows("DEBT", "text-orange-600")}
            {recurringDebtPayments.length === 0 && pending("DEBT").length === 0 && <div className="text-xs text-slate-400">—</div>}
          </div>
        </div>
      </div>
    </div>
  );
}
