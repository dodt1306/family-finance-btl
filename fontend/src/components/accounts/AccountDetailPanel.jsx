import { useCallback, useEffect, useState } from "react";
import { ArrowLeftRight } from "lucide-react";
import SidePanel from "@/components/SidePanel";
import { accountApi, transactionApi } from "@/api/api";
import { useToast } from "@/contexts/ToastContext";
import AdjustTransactionModal from "@/components/AdjustTransactionModal";
import TxEditModal from "./TxEditModal";
import { describeApiError } from "@/utils/apiErrors";
import { fmtDate } from "@/utils/loan";
import { ConfirmDialog, EmptyState, ErrorState, Money, SkeletonList } from "@/components/manage";
import { ACCOUNT_TYPE_LABEL, ENTRY_KIND_LABEL, TX_TYPE_LABEL } from "./accountTypes";

/** Thêm số 0 cho đủ 2 chữ số. */
const pad = (n) => String(n).padStart(2, "0");
/** Tháng hiện tại dạng YYYY-MM. */
const thisMonth = () => { const d = new Date(); return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`; };

/**
 * Bảng chi tiết tài khoản (007 US2): số dư, tổng vào / ra của khoảng đang lọc, lịch sử có số dư sau từng
 * dòng (tính trên toàn bộ lịch sử), lọc theo tháng hạch toán hoặc khoảng ngày giao dịch, "Xem thêm".
 */
export default function AccountDetailPanel({ account, onClose, onTransfer, onChanged, reloadKey }) {
  const toast = useToast();
  const [editTx, setEditTx] = useState(null);
  const [voidTx, setVoidTx] = useState(null);
  const [adjust, setAdjust] = useState(null);   // { transaction, mode }
  const [mode, setMode] = useState("month");
  const [month, setMonth] = useState(thisMonth());
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [data, setData] = useState(null);
  const [items, setItems] = useState([]);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  // Theo tháng = tháng hạch toán (khớp "Tháng này" trên danh sách và số dư tháng); khoảng ngày = ngày giao dịch.
  const range = mode === "month" ? { month } : { from: from || undefined, to: to || undefined };

  const load = useCallback(async (p = 0) => {
    setLoading(true);
    setError(null);
    try {
      const res = await accountApi.ledger(account.id, { ...range, page: p, size: 50 });
      setData(res);
      setItems((prev) => (p === 0 ? res.items : [...prev, ...res.items]));
      setPage(p);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [account.id, mode, month, from, to]);

  useEffect(() => { load(0); }, [load, reloadKey]);

  const more = data && items.length < data.totalItems;

  // Sau khi sửa / hủy / điều chỉnh: tải lại lịch sử và trang.
  const afterChange = () => { load(0); onChanged?.(); };

  const actions = (l) => {
    const tx = l.transaction;
    if (!tx || account.closed) return null;
    if (tx.debtPayment) {
      return <span className="text-[11px] text-slate-400">Sửa ở trang Khoản vay</span>;
    }
    const btn = "text-xs font-medium hover:underline";
    return tx.locked ? (
      <span className="flex gap-3">
        <button type="button" className={`${btn} text-indigo-600`} onClick={() => setAdjust({ transaction: tx, mode: "replace" })}>Điều chỉnh</button>
        <button type="button" className={`${btn} text-rose-600`} onClick={() => setAdjust({ transaction: tx, mode: "void" })}>Hủy</button>
      </span>
    ) : (
      <span className="flex gap-3">
        <button type="button" className={`${btn} text-indigo-600`} onClick={() => setEditTx(tx)}>Sửa</button>
        <button type="button" className={`${btn} text-rose-600`} onClick={() => setVoidTx(tx)}>Hủy</button>
      </span>
    );
  };

  return (
    <SidePanel open title={account.name} onClose={onClose} width="sm:max-w-2xl">
      <div className="space-y-4">
        <div className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-xs text-slate-500">{ACCOUNT_TYPE_LABEL[account.type] || account.type} · Số dư hiện tại</p>
            <p className="text-2xl font-bold"><Money value={data?.balance ?? account.balance} /></p>
          </div>
          {onTransfer && !account.closed && (
            <button type="button" onClick={() => onTransfer(account)} className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
              <ArrowLeftRight className="h-4 w-4" aria-hidden="true" /> Chuyển tiền
            </button>
          )}
        </div>

        <div className="flex flex-wrap items-end gap-2 rounded-2xl border border-slate-200 bg-white p-3 text-sm">
          <div className="flex rounded-lg border border-slate-300 p-0.5" role="tablist">
            {[["month", "Theo tháng"], ["range", "Khoảng ngày"]].map(([v, l]) => (
              <button key={v} type="button" role="tab" aria-selected={mode === v} onClick={() => setMode(v)}
                className={`rounded-md px-3 py-1 ${mode === v ? "bg-indigo-600 text-white" : "text-slate-600 hover:bg-slate-50"}`}>{l}</button>
            ))}
          </div>
          {mode === "month" ? (
            <input type="month" aria-label="Tháng" value={month} onChange={(e) => setMonth(e.target.value)}
              className="rounded-lg border border-slate-300 px-2 py-1.5" />
          ) : (
            <>
              <input type="date" aria-label="Từ ngày" value={from} onChange={(e) => setFrom(e.target.value)} className="rounded-lg border border-slate-300 px-2 py-1.5" />
              <span className="pb-1.5 text-slate-400">→</span>
              <input type="date" aria-label="Đến ngày" value={to} onChange={(e) => setTo(e.target.value)} className="rounded-lg border border-slate-300 px-2 py-1.5" />
            </>
          )}
        </div>

        {data && (
          <div className="grid grid-cols-2 gap-3">
            <div className="rounded-xl bg-emerald-50 px-3 py-2"><p className="text-xs text-emerald-700">Tổng vào</p><p className="font-semibold text-emerald-800"><Money value={data.totalIn} /></p></div>
            <div className="rounded-xl bg-rose-50 px-3 py-2"><p className="text-xs text-rose-700">Tổng ra</p><p className="font-semibold text-rose-800"><Money value={data.totalOut} /></p></div>
          </div>
        )}

        {error && <ErrorState message={error} onRetry={() => load(0)} />}
        {loading && items.length === 0 && <SkeletonList rows={5} />}
        {!loading && !error && data && items.length === 0 && (
          <EmptyState title="Không có giao dịch" description="Không có dòng nào trong khoảng thời gian đã chọn." />
        )}

        {items.length > 0 && (
          <>
            {/* Bảng trên màn hình rộng */}
            <div className="hidden overflow-hidden rounded-2xl border border-slate-200 bg-white sm:block">
              <table className="w-full text-sm">
                <thead className="bg-slate-50 text-xs text-slate-500">
                  <tr>
                    <th className="px-3 py-2 text-left font-medium">Ngày</th>
                    <th className="px-3 py-2 text-left font-medium">Mô tả</th>
                    <th className="px-3 py-2 text-right font-medium">Vào</th>
                    <th className="px-3 py-2 text-right font-medium">Ra</th>
                    <th className="px-3 py-2 text-right font-medium">Số dư sau</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {items.map((l) => (
                    <tr key={`${l.entryId}-${l.in}-${l.out}`} className={l.kind === "REVERSAL" ? "text-slate-400" : ""}>
                      <td className="whitespace-nowrap px-3 py-2">{fmtDate(l.date)}</td>
                      <td className="px-3 py-2"><LineDesc l={l} /><div className="mt-0.5">{actions(l)}</div></td>
                      <td className="px-3 py-2 text-right">{l.in > 0 && <Money value={l.in} className="text-emerald-700" />}</td>
                      <td className="px-3 py-2 text-right">{l.out > 0 && <Money value={l.out} className="text-rose-700" />}</td>
                      <td className="px-3 py-2 text-right font-medium"><Money value={l.balanceAfter} /></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {/* Thẻ trên điện thoại */}
            <ul className="space-y-2 sm:hidden">
              {items.map((l) => (
                <li key={`${l.entryId}-${l.in}-${l.out}`} className="rounded-xl border border-slate-200 bg-white p-3 text-sm">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0"><LineDesc l={l} /><p className="text-xs text-slate-500">{fmtDate(l.date)}</p><div className="mt-1">{actions(l)}</div></div>
                    <div className="text-right">
                      {l.in > 0 ? <Money value={l.in} signed className="font-semibold text-emerald-700" /> : <Money value={-l.out} className="font-semibold" />}
                      <p className="text-xs text-slate-500">Số dư <Money value={l.balanceAfter} /></p>
                    </div>
                  </div>
                </li>
              ))}
            </ul>
            {more && (
              <button type="button" onClick={() => load(page + 1)} disabled={loading}
                className="btn btn-sm w-full border border-slate-300 bg-white hover:bg-slate-50 disabled:opacity-60">
                {loading ? "Đang tải…" : `Xem thêm (${data.totalItems - items.length} dòng)`}
              </button>
            )}
          </>
        )}
      </div>
      {editTx && <TxEditModal tx={editTx} onClose={() => setEditTx(null)} onSaved={afterChange} />}
      <ConfirmDialog open={!!voidTx} title="Hủy giao dịch này?"
        description="Sổ cái ghi bút toán hủy; dòng cũ vẫn còn trong lịch sử. Số dư các tài khoản liên quan được hoàn lại."
        confirmLabel="Hủy giao dịch" onCancel={() => setVoidTx(null)}
        onConfirm={async () => {
          await transactionApi.delete(voidTx.id, voidTx.version);
          toast.success("Đã hủy giao dịch");
          setVoidTx(null);
          afterChange();
        }} />
      {adjust && (
        <AdjustTransactionModal target={adjust} onClose={() => setAdjust(null)}
          onDone={() => { toast.success("Đã ghi điều chỉnh"); afterChange(); }} />
      )}
    </SidePanel>
  );
}

/** Mô tả một dòng sổ cái. */
function LineDesc({ l }) {
  const desc = l.note || (l.counterAccountName ? `${TX_TYPE_LABEL[l.type] || l.type} · ${l.counterAccountName}` : TX_TYPE_LABEL[l.type] || l.type);
  return (
    <div className="min-w-0">
      <p className="truncate font-medium text-slate-800">{desc}</p>
      <p className="flex flex-wrap gap-1 text-[11px] text-slate-500">
        <span>{TX_TYPE_LABEL[l.type] || l.type}</span>
        {l.kind !== "ORIGINAL" && <span className="rounded bg-slate-100 px-1">{ENTRY_KIND_LABEL[l.kind] || l.kind}</span>}
        {l.counterAccountName && <span>↔ {l.counterAccountName}</span>}
        {l.fundName && <span>· Quỹ {l.fundName}</span>}
      </p>
    </div>
  );
}
