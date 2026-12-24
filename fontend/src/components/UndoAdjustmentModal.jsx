import { useEffect, useRef, useState } from "react";
import { transactionApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";
import { monthLabel } from "@/components/sections/PriorPeriodAdjustmentSection";

/**
 * 012: hoàn tác một điều chỉnh kỳ trước. Giao dịch gốc của tháng đã chốt được ghi lại, giao dịch thay thế (nếu có)
 * bị hủy; mọi thứ chỉ ghi thêm bút toán nên lịch sử vẫn đầy đủ. Lý do bắt buộc.
 */
export default function UndoAdjustmentModal({ adjustment, onClose, onDone }) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const requestIdRef = useRef(null);

  useEffect(() => {
    if (!adjustment) return;
    setReason("");
    setError(null);
    requestIdRef.current = typeof crypto !== "undefined" && crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}`;
  }, [adjustment]);

  if (!adjustment) return null;
  const a = adjustment;

  const submit = async (e) => {
    e.preventDefault();
    if (!reason.trim()) {
      setError("Vui lòng nhập lý do hoàn tác.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await transactionApi.undoAdjustment(a.originalId, {
        reason: reason.trim(),
        requestId: requestIdRef.current,
        ...(a.originalVersion != null && { expectedVersion: a.originalVersion }),
      });
      await onDone?.();
      onClose();
    } catch (err) {
      // Thông báo PERIOD_CLOSED của hoàn tác đã nói rõ tháng nào; gợi ý chung "dùng Điều chỉnh" không áp dụng.
      setError(err?.code === "PERIOD_CLOSED" && err.message ? err.message : describeApiError(err));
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
        <div className="bg-gradient-to-r from-rose-500 to-amber-500 text-white px-4 sm:px-5 py-3 flex items-center justify-between">
          <h3 className="font-bold">Hoàn tác điều chỉnh</h3>
          <button type="button" onClick={onClose} className="text-xl p-1" aria-label="Đóng">✕</button>
        </div>

        <div className="p-4 sm:p-5 space-y-4 overflow-y-auto">
          <div className="rounded-lg bg-slate-50 px-3 py-2 text-sm space-y-1">
            <div className="text-slate-700">{a.note || a.type}</div>
            <div className="text-xs text-slate-500">
              Giao dịch tháng {monthLabel(a.originalMonth)} · {formatVND(a.amount)}
            </div>
            <div className="text-xs text-amber-800">Lý do điều chỉnh: {a.reason || "—"}</div>
          </div>

          <ul className="text-sm text-slate-700 list-disc pl-5 space-y-1">
            <li>Giao dịch gốc {formatVND(a.amount)} của tháng {monthLabel(a.originalMonth)} được khôi phục.</li>
            {a.replacementId && (
              <li>Giao dịch thay thế {formatVND(a.replacementAmount)} bị hủy.</li>
            )}
            <li>
              "Điều chỉnh kỳ trước" của tháng {monthLabel(a.adjustmentMonth)} trở về như trước khi điều chỉnh;
              bản chốt tháng {monthLabel(a.originalMonth)} không đổi.
            </li>
            <li>Lịch sử vẫn giữ đủ lần điều chỉnh và lần hoàn tác này.</li>
          </ul>

          {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

          <label className="block">
            <span className="block text-xs text-slate-600 mb-1">Lý do hoàn tác (bắt buộc)</span>
            <input
              type="text"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              className="input"
              placeholder="Ví dụ: điều chỉnh nhầm, số cũ mới đúng"
              autoFocus
            />
          </label>
        </div>

        <div className="px-4 sm:px-5 py-3 border-t flex justify-end gap-2">
          <button type="button" onClick={onClose} className="btn border border-slate-300 hover:bg-slate-50">Đóng</button>
          <button type="submit" disabled={busy} className="btn bg-rose-600 text-white hover:bg-rose-700 disabled:opacity-50">
            {busy ? "Đang ghi…" : "Hoàn tác điều chỉnh"}
          </button>
        </div>
      </form>
    </div>
  );
}
