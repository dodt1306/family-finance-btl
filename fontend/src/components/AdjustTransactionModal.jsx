import { useEffect, useRef, useState } from "react";
import { transactionApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";

/** Tháng hiện tại dạng YYYY-MM. */
const currentMonth = () => new Date().toISOString().slice(0, 7);

/**
 * Điều chỉnh giao dịch thuộc tháng đã chốt (US4): ghi vào một tháng đang mở, lý do bắt buộc.
 * mode "void": chỉ đảo (tương đương hủy). mode "replace": đảo + ghi giá trị đúng.
 */
export default function AdjustTransactionModal({ target, onClose, onDone }) {
  const tx = target?.transaction;
  const [reason, setReason] = useState("");
  const [closingMonth, setClosingMonth] = useState(currentMonth());
  const [withReplacement, setWithReplacement] = useState(false);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const requestIdRef = useRef(null);

  useEffect(() => {
    if (!tx) return;
    setReason("");
    setClosingMonth(currentMonth());
    setWithReplacement(target.mode === "replace");
    setAmount(String(tx.amount ?? ""));
    setDate(new Date().toISOString().slice(0, 10));
    setNote(tx.note || tx.name || "");
    setError(null);
    requestIdRef.current = typeof crypto !== "undefined" && crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}`;
  }, [tx, target?.mode]);

  if (!tx) return null;

  const submit = async (e) => {
    e.preventDefault();
    if (!reason.trim()) {
      setError("Vui lòng nhập lý do điều chỉnh.");
      return;
    }
    const body = {
      reason: reason.trim(),
      closingMonth,
      requestId: requestIdRef.current,
      ...(tx.version != null && { expectedVersion: tx.version }),
    };
    if (withReplacement) {
      body.replacement = {
        type: tx.type,
        amount: Number(amount),
        date,
        note,
        accountFrom: tx.fromAccount ?? tx.accountFrom ?? null,
        accountTo: tx.toAccount ?? tx.accountTo ?? null,
        fundId: tx.fundId ?? null,
        liabilityId: tx.liabilityId ?? null,
        source: "MANUAL",
      };
    }
    setBusy(true);
    setError(null);
    try {
      await transactionApi.adjust(tx.id, body);
      await onDone?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <form
        onSubmit={submit}
        className="bg-white w-full sm:max-w-lg max-h-[90vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden"
      >
        <div className="bg-gradient-to-r from-amber-500 to-orange-500 text-white px-4 sm:px-5 py-3 flex items-center justify-between">
          <h3 className="font-bold">Điều chỉnh giao dịch tháng đã chốt</h3>
          <button type="button" onClick={onClose} className="text-xl p-1">✕</button>
        </div>

        <div className="p-4 sm:p-5 space-y-4 overflow-y-auto">
          <div className="rounded-lg bg-slate-50 px-3 py-2 text-sm">
            <div className="text-slate-700">{tx.note || tx.name || tx.type}</div>
            <div className="text-xs text-slate-500">{tx.date} · {formatVND(tx.amount)}</div>
          </div>
          <p className="text-xs text-slate-500">
            Bản chốt của tháng cũ được giữ nguyên. Điều chỉnh được ghi vào tháng đang mở bên dưới và hiển thị tách riêng
            ở mục "Điều chỉnh kỳ trước".
          </p>

          {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

          <label className="block">
            <span className="block text-xs text-slate-600 mb-1">Lý do (bắt buộc)</span>
            <input type="text" value={reason} onChange={(e) => setReason(e.target.value)} className="input" placeholder="Ví dụ: nhập sai số tiền" />
          </label>

          <label className="block">
            <span className="block text-xs text-slate-600 mb-1">Ghi vào tháng (phải là tháng đang mở)</span>
            <input type="month" value={closingMonth} onChange={(e) => setClosingMonth(e.target.value)} className="input" required />
          </label>

          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input type="checkbox" checked={withReplacement} onChange={(e) => setWithReplacement(e.target.checked)} />
            Ghi giá trị đúng thay thế (bỏ chọn = chỉ hủy giao dịch gốc)
          </label>

          {withReplacement && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label className="block">
                <span className="block text-xs text-slate-600 mb-1">Số tiền đúng</span>
                <input type="number" min={1} value={amount} onChange={(e) => setAmount(e.target.value)} className="input" required />
              </label>
              <label className="block">
                <span className="block text-xs text-slate-600 mb-1">Ngày</span>
                <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input" required />
              </label>
              <label className="block sm:col-span-2">
                <span className="block text-xs text-slate-600 mb-1">Ghi chú</span>
                <input type="text" value={note} onChange={(e) => setNote(e.target.value)} className="input" />
              </label>
            </div>
          )}
        </div>

        <div className="px-4 sm:px-5 py-3 border-t flex justify-end gap-2">
          <button type="button" onClick={onClose} className="btn border border-slate-300 hover:bg-slate-50">Huỷ</button>
          <button type="submit" disabled={busy} className="btn bg-amber-600 text-white hover:bg-amber-700 disabled:opacity-50">
            {busy ? "Đang ghi…" : withReplacement ? "Ghi điều chỉnh" : "Hủy bằng điều chỉnh"}
          </button>
        </div>
      </form>
    </div>
  );
}
