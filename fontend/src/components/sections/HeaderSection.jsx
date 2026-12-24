import { formatVND } from "@/utils/money";

// 008: giá trị null (thiếu summary.flow) hiện "—".
const fmt = (v) => (v === null || v === undefined ? "—" : formatVND(v));

/** Phần đầu trang Chi tiết tháng. */
export default function HeaderSection({
  monthNames,
  monthIndex,
  year,
  computedIncome,
  computedExpense,
  computedTransfer,
  computedSpendable,
  onPrevMonth,
  onNextMonth,
}) {
  return (
    <header className="bg-white border-b sticky top-0 z-10 safe-area-inset-top">
      {/* Top row - Month navigation */}
      <div className="max-w-screen-2xl mx-auto px-4 sm:px-6 py-3 flex items-center justify-between">
        <div className="flex items-center gap-2 sm:gap-4">
          <button onClick={onPrevMonth} className="p-2 rounded-lg hover:bg-slate-100 active:bg-slate-200 text-slate-500 touch-target">◀</button>
          <h1 className="text-base sm:text-lg font-bold text-slate-800 whitespace-nowrap">{monthNames[monthIndex]}, {year}</h1>
          <button onClick={onNextMonth} className="p-2 rounded-lg hover:bg-slate-100 active:bg-slate-200 text-slate-500 touch-target">▶</button>
        </div>
        
        {/* Summary - Hidden on mobile, shown on desktop */}
        <div className="hidden lg:flex items-center gap-6 text-sm">
          <div className="flex items-center gap-2">
            <span className="text-slate-500">Thu nhập:</span>
            <span className="font-semibold text-emerald-600">{fmt(computedIncome)}</span>
          </div>
          <div className="flex items-center gap-2">
            <span className="text-slate-500">Chi tiêu:</span>
            <span className="font-semibold text-rose-600">{fmt(computedExpense)}</span>
          </div>
          <div className="flex items-center gap-2">
            <span className="text-slate-500">Chuyển:</span>
            <span className="font-semibold text-blue-600">{fmt(computedTransfer)}</span>
          </div>
          <div className={`px-4 py-2 rounded-lg font-bold ${computedSpendable < 0 ? "bg-rose-100 text-rose-700" : "bg-emerald-100 text-emerald-700"}`}>
            Còn lại: {fmt(computedSpendable)}
            {computedSpendable < 0 && <span className="ml-2">⚠️</span>}
          </div>
        </div>
        
        <button className="p-2 rounded-lg hover:bg-slate-100 text-slate-500 hidden sm:block">⚙️</button>
      </div>
      
      {/* Mobile Summary - Grid layout */}
      <div className="lg:hidden border-t bg-slate-50/50 px-3 py-2">
        <div className="grid grid-cols-4 gap-1">
          <div className="flex flex-col items-center px-1 py-1 bg-emerald-50 rounded-lg">
            <span className="text-[10px] text-emerald-600">Thu</span>
            <span className="font-semibold text-emerald-700 text-xs">{fmt(computedIncome)}</span>
          </div>
          <div className="flex flex-col items-center px-1 py-1 bg-rose-50 rounded-lg">
            <span className="text-[10px] text-rose-600">Chi</span>
            <span className="font-semibold text-rose-700 text-xs">{fmt(computedExpense)}</span>
          </div>
          <div className="flex flex-col items-center px-1 py-1 bg-blue-50 rounded-lg">
            <span className="text-[10px] text-blue-600">Chuyển</span>
            <span className="font-semibold text-blue-700 text-xs">{fmt(computedTransfer)}</span>
          </div>
          <div className={`flex flex-col items-center px-1 py-1 rounded-lg ${computedSpendable < 0 ? "bg-rose-100" : "bg-emerald-100"}`}>
            <span className={`text-[10px] ${computedSpendable < 0 ? "text-rose-600" : "text-emerald-600"}`}>Còn</span>
            <span className={`font-bold text-xs ${computedSpendable < 0 ? "text-rose-700" : "text-emerald-700"}`}>{fmt(computedSpendable)}</span>
          </div>
        </div>
      </div>
    </header>
  );
}
