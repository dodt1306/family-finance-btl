import { formatVND } from "@/utils/money";
import PendingSuggestionRow from "./PendingSuggestionRow";

/** Khối thu nhập trong tháng. */
export default function IncomeSection({
  recurringIncomes = [],
  manualIncomes = [],
  totalRecurringIncome = 0,
  totalManualIncome = 0,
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
  const totalIncome = totalRecurringIncome + totalManualIncome;

  return (
    <div className="bg-emerald-50 rounded-xl border border-emerald-200 overflow-hidden">
      <div className="section-header border-emerald-200">
        <h2 className="font-bold text-emerald-800 flex items-center gap-2 text-sm sm:text-base">
          💰 Thu nhập
          <span className="text-xs sm:text-sm font-normal text-emerald-600">({formatVND(totalIncome)})</span>
        </h2>
        <button onClick={onAdd} className="btn btn-sm bg-emerald-600 text-white hover:bg-emerald-700 text-xs sm:text-sm w-full sm:w-auto">
          + Thêm thu nhập
        </button>
      </div>
      <div className="grid md:grid-cols-2 divide-y md:divide-y-0 md:divide-x divide-emerald-200">
        {/* Thu nhập cố định */}
        <div className="p-3 sm:p-4 flex flex-col">
          <div className="text-xs font-medium text-emerald-600 mb-2 uppercase tracking-wide">Cố định hàng tháng</div>
          <div className="space-y-1 flex-grow">
            {/* 005 FR-022: giao dịch cố định sửa / hủy như giao dịch thường */}
            {recurringIncomes.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-emerald-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(item)}>
                <button
                  onClick={(e) => { e.stopPropagation(); onDelete?.(item); }}
                  className="text-slate-300 hover:text-rose-500"
                >
                  ✕
                </button>
                <span className="text-slate-700 truncate text-sm flex-1 ml-1.5">{item.note || item.name}</span>
                <span className="text-emerald-600 font-medium text-sm ml-2 flex-shrink-0">+{formatVND(item.amount)}</span>
              </div>
            ))}
            {pendingSuggestions.map((s) => (
              <PendingSuggestionRow key={`${s.recurringItemId}|${s.month}`} suggestion={s} sign="+"
                amountCls="text-emerald-600" describeTarget={describeTarget} busy={isSuggestionBusy?.(s)}
                onAccept={onAcceptSuggestion} onEdit={onEditSuggestion} />
            ))}
            {recurringIncomes.length === 0 && pendingSuggestions.length === 0 && (
              <div className="text-sm text-slate-400 py-1">Chưa có</div>
            )}
          </div>
          <div className="mt-2 pt-2 border-t border-emerald-200 flex justify-between text-sm font-semibold">
            <span className="text-emerald-700">Tổng cố định</span>
            <span className="text-emerald-700">{formatVND(totalRecurringIncome)}</span>
          </div>
        </div>
        {/* Thu nhập phát sinh */}
        <div className="p-3 sm:p-4 flex flex-col">
          <div className="text-xs font-medium text-emerald-600 mb-2 uppercase tracking-wide">Phát sinh trong tháng</div>
          <div className="space-y-1 flex-grow">
            {manualIncomes.map((item) => (
              <div key={item.id} className="flex items-center py-1.5 hover:bg-emerald-100 rounded cursor-pointer -mx-1 px-1" onClick={() => onEdit?.(item)}>
                <button 
                  onClick={(e) => { e.stopPropagation(); onDelete?.(item); }} 
                  className="text-slate-300 hover:text-rose-500"
                >
                  ✕
                </button>
                <span className="text-slate-400 text-xs hidden sm:inline ml-1">{item.date}</span>
                <span className="text-slate-700 truncate text-sm flex-1 ml-1.5">{item.note || item.name || "—"}</span>
                <span className="text-emerald-600 font-medium text-sm ml-2">+{formatVND(item.amount)}</span>
              </div>
            ))}
            {manualIncomes.length === 0 && <div className="text-sm text-slate-400 py-1">Chưa có</div>}
          </div>
          <div className="mt-2 pt-2 border-t border-emerald-200 flex justify-between text-sm font-semibold">
            <span className="text-emerald-700">Tổng phát sinh</span>
            <span className="text-emerald-700">{formatVND(totalManualIncome)}</span>
          </div>
        </div>
      </div>
    </div>
  );
}