/** Nhãn + ô nhập + gợi ý / lỗi, dùng trong các form 007. */
export default function Field({ label, hint, required, children }) {
  return (
    <label className="block">
      <span className="mb-1 block text-sm font-medium text-slate-700">
        {label}{required && <span className="text-rose-500"> *</span>}
      </span>
      {children}
      {hint && <span className="mt-1 block text-xs text-slate-500">{hint}</span>}
    </label>
  );
}

/** Thông báo lỗi trong form. */
export function FormError({ message }) {
  if (!message) return null;
  return <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{message}</p>;
}

/** Hàng nút cuối form. */
export function FormActions({ onCancel, busy, submitLabel = "Lưu", disabled }) {
  return (
    <div className="flex justify-end gap-2 pt-1">
      <button type="button" onClick={onCancel} className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hủy</button>
      <button type="submit" disabled={busy || disabled} className="btn btn-sm btn-primary disabled:opacity-60">
        {busy ? "Đang lưu…" : submitLabel}
      </button>
    </div>
  );
}
