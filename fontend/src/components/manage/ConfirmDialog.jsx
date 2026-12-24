import { useState } from "react";
import Modal from "@/components/Modal";
import { describeApiError } from "@/utils/apiErrors";

/**
 * Hộp xác nhận trước thao tác không hoàn tác (007 FR-005). onConfirm trả Promise; lỗi hiện ngay trong hộp.
 */
export default function ConfirmDialog({ open, title, description, confirmLabel = "Xác nhận", cancelLabel = "Hủy", tone = "danger", onCancel, onConfirm }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  if (!open) return null;
  const run = async () => {
    setBusy(true);
    setError(null);
    try {
      await onConfirm();
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setBusy(false);
    }
  };
  const btn = tone === "danger" ? "bg-rose-600 hover:bg-rose-700" : "bg-indigo-600 hover:bg-indigo-700";
  return (
    <Modal open={open} title={title} onClose={busy ? () => {} : onCancel} maxWidth="sm:max-w-md">
      <div className="space-y-4">
        {description && <div className="text-sm text-slate-600">{description}</div>}
        {error && <p role="alert" className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</p>}
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onCancel} disabled={busy} className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">{cancelLabel}</button>
          <button type="button" onClick={run} disabled={busy} className={`btn btn-sm text-white disabled:opacity-60 ${btn}`}>
            {busy ? "Đang xử lý…" : confirmLabel}
          </button>
        </div>
      </div>
    </Modal>
  );
}
