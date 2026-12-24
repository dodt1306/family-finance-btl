import { useCallback, useEffect, useState } from "react";
import SidePanel from "@/components/SidePanel";
import { fundApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { fmtDate } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { ConfirmDialog, EmptyState, ErrorState, Money, ProgressBar, SkeletonList, StatusBadge } from "@/components/manage";

/** Tháng hiện tại dạng YYYY-MM. */
const thisMonth = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`; };

/** Lịch sử một quỹ (007 FR-036): giao dịch gắn quỹ + phân bổ, số dư sau dòng; hủy lô phân bổ tháng đang mở. */
export default function FundDetailPanel({ fund, onClose, onChanged }) {
  const toast = useToast();
  const [month, setMonth] = useState(thisMonth());
  const [data, setData] = useState(null);
  const [items, setItems] = useState([]);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [reverse, setReverse] = useState(null);

  const load = useCallback(async (p = 0) => {
    setLoading(true);
    setError(null);
    try {
      const res = await fundApi.history(fund.id, { month, page: p, size: 50 });
      setData(res);
      setItems((prev) => (p === 0 ? res.items : [...prev, ...res.items]));
      setPage(p);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [fund.id, month]);

  useEffect(() => { load(0); }, [load]);

  return (
    <SidePanel open title={fund.name} onClose={onClose} width="sm:max-w-xl">
      <div className="space-y-4">
        <div className="space-y-3 rounded-2xl border border-slate-200 bg-white p-4">
          <div className="flex items-center justify-between gap-2">
            <div>
              <p className="text-xs text-slate-500">Số dư quỹ</p>
              <p className="text-2xl font-bold"><Money value={data?.balance ?? fund.balance} /></p>
            </div>
            <div className="flex gap-1">
              {fund.locked && <StatusBadge status="LOCKED" />}
              {fund.closed && <StatusBadge status="CLOSED" />}
            </div>
          </div>
          {fund.targetAmount && (
            <ProgressBar value={fund.progressPct} label={<>Mục tiêu <Money value={fund.targetAmount} /></>} tone="positive" />
          )}
        </div>

        <label className="flex items-center gap-2 text-sm text-slate-600">
          Tháng
          <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} className="rounded-lg border border-slate-300 px-2 py-1.5" />
          <button type="button" onClick={() => setMonth("")} className="text-xs text-indigo-600 hover:underline">Mọi tháng</button>
        </label>

        {error && <ErrorState message={error} onRetry={() => load(0)} />}
        {loading && items.length === 0 && <SkeletonList rows={4} />}
        {!loading && !error && data && items.length === 0 && <EmptyState title="Chưa có biến động" description="Không có dòng nào trong tháng đã chọn." />}

        <ul className="space-y-2">
          {items.map((l, i) => (
            <li key={`${l.batchId || l.transactionId}-${i}`} className={`rounded-xl border border-slate-200 bg-white p-3 text-sm ${l.kind === "REVERSAL" ? "opacity-60" : ""}`}>
              <div className="flex items-start justify-between gap-2">
                <div className="min-w-0">
                  <p className="truncate font-medium text-slate-800">
                    {l.note || (l.source === "MOVEMENT" ? (l.in > 0 ? `Nhận từ ${l.counterFundName || "chưa phân bổ"}` : `Chuyển sang ${l.counterFundName || "chưa phân bổ"}`) : "Giao dịch")}
                  </p>
                  <p className="text-xs text-slate-500">
                    {fmtDate(l.date)} · {l.source === "MOVEMENT" ? "Phân bổ" : "Giao dịch"}{l.kind === "REVERSAL" ? " · Hủy" : ""}
                  </p>
                </div>
                <div className="text-right">
                  {l.in > 0 ? <Money value={l.in} signed className="font-semibold text-emerald-700" /> : <Money value={-l.out} className="font-semibold" />}
                  <p className="text-xs text-slate-500">Số dư <Money value={l.balanceAfter} /></p>
                </div>
              </div>
              {l.reversible && (
                <button type="button" onClick={() => setReverse(l)} className="mt-2 text-xs font-medium text-rose-600 hover:underline">Hủy lần phân bổ này</button>
              )}
            </li>
          ))}
        </ul>
        {data && items.length < data.totalItems && (
          <button type="button" onClick={() => load(page + 1)} disabled={loading} className="btn btn-sm w-full border border-slate-300 bg-white hover:bg-slate-50">
            Xem thêm
          </button>
        )}
      </div>
      <ConfirmDialog open={!!reverse} title="Hủy lần phân bổ?"
        description="Ghi các dòng đảo cho cả lần phân bổ này (mọi quỹ trong lần đó). Lịch sử cũ vẫn được giữ."
        confirmLabel="Hủy phân bổ" onCancel={() => setReverse(null)}
        onConfirm={async () => {
          await fundApi.reverseBatch(reverse.batchId);
          toast.success("Đã hủy lần phân bổ");
          setReverse(null);
          load(0);
          onChanged?.();
        }} />
    </SidePanel>
  );
}
