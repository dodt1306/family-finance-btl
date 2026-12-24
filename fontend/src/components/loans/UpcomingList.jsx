import { CalendarClock } from "lucide-react";
import { fmtDate } from "@/utils/loan";
import { Money, StatusBadge } from "@/components/manage";

/**
 * Khu "Sắp đến hạn" (007 FR-022): kỳ quá hạn trước, rồi kỳ đến hạn trong 30 ngày tới. Gốc / lãi / tổng lấy
 * từ lịch trả nên khớp số form trả nợ tự điền.
 */
export default function UpcomingList({ items, onPay }) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm">
      <div className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <CalendarClock className="h-4 w-4 text-indigo-600" aria-hidden="true" />
        <h2 className="font-semibold text-slate-800">Sắp đến hạn</h2>
        <span className="text-xs text-slate-500">30 ngày tới và các kỳ quá hạn</span>
      </div>
      {(!items || items.length === 0) ? (
        <p className="px-4 py-6 text-center text-sm text-slate-500">Không có kỳ nào trong 30 ngày tới.</p>
      ) : (
        <ul className="divide-y divide-slate-100">
          {items.map((u) => {
            const days = Math.round((new Date(u.dueDate) - today) / 86400000);
            return (
              <li key={`${u.liabilityId}-${u.installmentNo ?? "due"}`} className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center">
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="truncate font-medium text-slate-800">{u.name}</span>
                    {u.installmentNo != null && <span className="text-xs text-slate-500">Kỳ {u.installmentNo}</span>}
                    {u.overdueDays > 0
                      ? <StatusBadge status="OVERDUE" text={u.hasLoanTerms ? `Quá hạn ${u.overdueDays} ngày` : `Quá hẹn ${u.overdueDays} ngày`} />
                      : <StatusBadge status="ACTIVE" text={days <= 0 ? "Đến hạn hôm nay" : `Còn ${days} ngày`} />}
                  </div>
                  <p className="text-xs text-slate-500">
                    Hạn {fmtDate(u.dueDate)}
                    {u.hasLoanTerms && <> · gốc <Money value={u.principal} /> + lãi <Money value={u.interest} /></>}
                  </p>
                </div>
                <div className="flex items-center justify-between gap-3 sm:justify-end">
                  <Money value={u.total} className="text-lg font-bold text-slate-900" />
                  <button type="button" onClick={() => onPay(u)} className="btn btn-sm btn-primary">Trả ngay</button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
