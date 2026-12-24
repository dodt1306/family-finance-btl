import { useState } from "react";
import { formatVND } from "@/utils/money";
import { useToast } from "@/contexts/ToastContext";
import { KIND_LABEL } from "@/components/RecurringItemFormModal";

/** YYYY-MM sang mm/yyyy. */
const monthLabel = (m) => (m ? m.split("-").reverse().join("/") : "");
/** Ngày ISO sang dd/mm. */
const dayLabel = (d) => (d ? d.slice(8, 10) + "/" + d.slice(5, 7) : "");
const KIND_CLS = {
  INCOME: "text-emerald-700",
  EXPENSE: "text-rose-700",
  FUND: "text-purple-700",
  DEBT: "text-orange-700",
};
const KIND_BADGE = {
  INCOME: "bg-emerald-100 text-emerald-700",
  EXPENSE: "bg-rose-100 text-rose-700",
  FUND: "bg-purple-100 text-purple-700",
  DEBT: "bg-orange-100 text-orange-700",
};

/**
 * Danh sách gợi ý thu chi cố định đang chờ (spec 005 FR-020), dùng trong ngăn thông báo (chuông):
 * ✓ ở đầu dòng = đồng ý ngay; bấm vào dòng = sửa rồi đồng ý; "Bỏ qua" (kèm Hoàn tác); "Đồng ý tất cả".
 * Kết quả / lỗi hiện bằng thông báo góc dưới trái.
 *
 * describeTarget(item) -> mô tả tài khoản / quỹ / khoản nợ.
 */
export default function RecurringSuggestionsPanel({ suggestions, onEdit, describeTarget }) {
  const { items, totalIncome, totalExpense, currentMonth, busyKey, keyOf, quickAccept, acceptAll, skip, unskip } = suggestions;
  const toast = useToast();
  const [confirmAll, setConfirmAll] = useState(false);

  const needsModal = (it) => it.needsTarget || (it.periodClosed && it.month !== currentMonth);
  const ready = items.filter((it) => !needsModal(it));
  const readyIncome = ready.filter((it) => it.kind === "INCOME").reduce((s, it) => s + it.amount, 0);
  const readyExpense = ready.filter((it) => it.kind !== "INCOME").reduce((s, it) => s + it.amount, 0);
  const allBusy = busyKey === "ALL";

  const onAccept = async (it) => {
    if (needsModal(it)) return onEdit(it);
    try {
      await quickAccept(it);
      toast.success(`Đã ghi "${it.name}" ${it.kind === "INCOME" ? "+" : "−"}${formatVND(it.amount)}`);
    } catch {
      /* lỗi đã chuyển thành thông báo */
    }
    return undefined;
  };
  const onSkip = async (it) => {
    try {
      await skip(it);
      toast.info(`Đã bỏ qua "${it.name}" tháng ${monthLabel(it.month)}.`, {
        action: { label: "Hoàn tác", onClick: () => unskip(it).catch(() => {}) },
      });
    } catch {
      /* lỗi đã chuyển thành thông báo */
    }
  };
  const runAll = async () => {
    setConfirmAll(false);
    const { done, failed } = await acceptAll(ready);
    if (done) toast.success(`Đã ghi ${done} giao dịch từ gợi ý.`);
    failed.forEach((f) => toast.error(`Không ghi được "${f.item.name}": ${f.message}`));
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs sm:text-sm">
        <span className="text-slate-600">Thu chờ <b className="text-emerald-700">{formatVND(totalIncome)}</b></span>
        <span className="text-slate-600">Chi chờ <b className="text-rose-700">{formatVND(totalExpense)}</b></span>
      </div>

      {ready.length > 1 && (confirmAll ? (
        <div role="alertdialog" className="rounded-lg border border-emerald-300 bg-emerald-50 px-3 py-2 text-sm text-emerald-900 space-y-2">
          <p>
            Ghi <b>{ready.length}</b> giao dịch: thu <b>+{formatVND(readyIncome)}</b>, chi <b>−{formatVND(readyExpense)}</b>
            {items.length > ready.length && <> · {items.length - ready.length} gợi ý cần chọn lại tài khoản / tháng nên làm riêng</>}.
          </p>
          <div className="flex gap-2">
            <button type="button" onClick={runAll} className="btn btn-sm bg-emerald-600 text-white hover:bg-emerald-700 text-xs sm:text-sm">Xác nhận</button>
            <button type="button" onClick={() => setConfirmAll(false)} className="btn btn-sm bg-white border border-slate-300 text-slate-600 text-xs sm:text-sm">Hủy</button>
          </div>
        </div>
      ) : (
        <button
          type="button"
          disabled={!!busyKey}
          onClick={() => setConfirmAll(true)}
          className="w-full btn btn-sm bg-emerald-600 text-white hover:bg-emerald-700 disabled:opacity-50 text-sm"
        >
          {allBusy ? "Đang ghi…" : `✓ Đồng ý tất cả (${ready.length})`}
        </button>
      ))}

      {items.length === 0 ? (
        <p className="text-sm text-slate-500 py-6 text-center">🎉 Không còn gợi ý nào cần xử lý.</p>
      ) : (
        <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white">
          {items.map((it) => {
            const busy = allBusy || busyKey === keyOf(it);
            const redirect = it.periodClosed && it.month !== currentMonth;
            const target = describeTarget?.(it);
            return (
              <li
                key={keyOf(it)}
                className="px-3 py-2 cursor-pointer hover:bg-amber-50"
                onClick={() => !busy && onEdit(it)}
                title="Bấm để sửa rồi đồng ý"
              >
                <div className="flex items-center gap-2 min-w-0">
                  <button
                    type="button"
                    disabled={busy}
                    onClick={(e) => { e.stopPropagation(); onAccept(it); }}
                    aria-label={`Đồng ý gợi ý ${it.name}`}
                    title={needsModal(it) ? "Đồng ý (cần chọn lại)" : "Đồng ý"}
                    className="h-6 w-6 shrink-0 rounded-full border border-amber-400 text-amber-600 text-xs flex items-center justify-center hover:bg-amber-500 hover:text-white disabled:opacity-40"
                  >
                    {busyKey === keyOf(it) ? "…" : "✓"}
                  </button>
                  <span className={`text-[10px] px-1.5 py-0.5 rounded shrink-0 ${KIND_BADGE[it.kind]}`}>{KIND_LABEL[it.kind]}</span>
                  <span className="font-medium text-slate-800 truncate flex-1 min-w-0">{it.name}</span>
                  <b className={`text-sm whitespace-nowrap ${KIND_CLS[it.kind]}`}>
                    {it.kind === "INCOME" ? "+" : "−"}{formatVND(it.amount)}
                  </b>
                </div>
                <div className="mt-0.5 pl-8 flex items-center gap-2 text-[11px] text-slate-500">
                  <span className="flex-1 min-w-0 truncate">
                    📅 {redirect ? `ghi vào ${monthLabel(currentMonth)}` : dayLabel(it.suggestedDate)}
                    {it.month !== currentMonth && <> · tháng {monthLabel(it.month)}</>}
                    {it.periodClosed && <> · 🔒 đã khóa</>}
                    {target && <> · {target}</>}
                    {it.note && it.note !== it.name && <> · {it.note}</>}
                    {it.needsTarget && <span className="text-rose-600"> · cần chọn lại tài khoản</span>}
                  </span>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={(e) => { e.stopPropagation(); onSkip(it); }}
                    className="text-slate-400 hover:text-rose-600 disabled:opacity-40 shrink-0"
                  >
                    Bỏ qua
                  </button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
