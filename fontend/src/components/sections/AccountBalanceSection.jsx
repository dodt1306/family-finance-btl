import { formatVND } from "@/utils/money";

/** Khối số dư tài khoản. */
export default function AccountBalanceSection({
  cashAccounts,
  salaryAccounts,
  savingsAccounts,
  advanceAccounts,
}) {
  const cashBalance = cashAccounts.filter(a => a.type === "CASH").reduce((s, a) => s + a.balance, 0);
  const salaryBalance = salaryAccounts.reduce((s, a) => s + a.balance, 0);
  const savingsBalance = savingsAccounts.reduce((s, a) => s + a.balance, 0);
  const advanceBalance = advanceAccounts.reduce((s, a) => s + a.balance, 0);

  // Count visible items for dynamic grid
  const visibleCount = 1 
    + (salaryAccounts.length > 0 ? 1 : 0) 
    + (savingsAccounts.length > 0 ? 1 : 0) 
    + (advanceAccounts.length > 0 && advanceBalance > 0 ? 1 : 0);

  return (
    <div className={`grid gap-2 sm:gap-3 grid-cols-${visibleCount} sm:grid-cols-${visibleCount}`} style={{ gridTemplateColumns: `repeat(${visibleCount}, minmax(0, 1fr))` }}>
      {/* Quỹ chung (CASH) */}
      <div className="bg-white rounded-lg sm:rounded-xl border border-slate-200 p-2 sm:p-3">
        <div className="text-[9px] sm:text-[10px] text-slate-500 uppercase tracking-wide">💵 Quỹ</div>
        <div className="text-xs sm:text-sm font-bold text-slate-800 truncate">{formatVND(cashBalance)}</div>
      </div>
      
      {/* Lương (SALARY) */}
      {salaryAccounts.length > 0 && (
        <div className="bg-violet-50 rounded-lg sm:rounded-xl border border-violet-200 p-2 sm:p-3">
          <div className="text-[9px] sm:text-[10px] text-violet-600 uppercase tracking-wide">💼 Lương</div>
          <div className="text-xs sm:text-sm font-bold text-violet-800 truncate">{formatVND(salaryBalance)}</div>
        </div>
      )}
      
      {/* Tiết kiệm (SAVINGS) */}
      {savingsAccounts.length > 0 && (
        <div className="bg-blue-50 rounded-lg sm:rounded-xl border border-blue-200 p-2 sm:p-3">
          <div className="text-[9px] sm:text-[10px] text-blue-600 uppercase tracking-wide">🏦 TK</div>
          <div className="text-xs sm:text-sm font-bold text-blue-800 truncate">{formatVND(savingsBalance)}</div>
        </div>
      )}
      
      {/* Tạm ứng (ADVANCE) */}
      {advanceAccounts.length > 0 && advanceBalance > 0 && (
        <div className="bg-cyan-50 rounded-lg sm:rounded-xl border border-cyan-200 p-2 sm:p-3">
          <div className="text-[9px] sm:text-[10px] text-cyan-600 uppercase tracking-wide">🔁 Ứng</div>
          <div className="text-xs sm:text-sm font-bold text-cyan-800 truncate">{formatVND(advanceBalance)}</div>
        </div>
      )}
    </div>
  );
}
