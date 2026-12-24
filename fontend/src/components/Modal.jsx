import { useEffect } from "react";

/**
 * Popup giữa màn hình (trên điện thoại trượt từ đáy lên). Đóng bằng ✕, Esc hoặc bấm ra ngoài.
 */
export default function Modal({ open, title, subtitle, onClose, maxWidth = "sm:max-w-xl", children }) {
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => { if (e.key === "Escape") onClose(); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-40 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div role="dialog" aria-modal="true" aria-label={title}
        className={`bg-slate-50 w-full ${maxWidth} max-h-[90vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden`}>
        <div className="flex items-start justify-between gap-3 px-5 py-3.5 border-b bg-white">
          <div className="min-w-0">
            <h2 className="font-bold text-slate-800">{title}</h2>
            {subtitle && <p className="text-xs text-slate-500 mt-0.5">{subtitle}</p>}
          </div>
          <button type="button" onClick={onClose} className="text-xl text-slate-400 hover:text-slate-700 p-1 -mt-1" aria-label="Đóng">✕</button>
        </div>
        <div className="flex-1 overflow-y-auto p-4 sm:p-5">{children}</div>
      </div>
    </div>
  );
}
