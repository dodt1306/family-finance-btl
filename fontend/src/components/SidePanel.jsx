import { useEffect } from "react";

/**
 * Ngăn trượt từ cạnh phải (thông báo, chốt sổ...). Đóng bằng ✕, Esc hoặc bấm ra ngoài.
 * Trên điện thoại chiếm toàn bộ chiều ngang.
 */
export default function SidePanel({ open, title, onClose, width = "sm:max-w-md", children }) {
  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => { if (e.key === "Escape") onClose(); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div className="fixed inset-0 z-40 flex justify-end bg-black/30" onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <aside
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className={`h-full w-full ${width} bg-slate-50 shadow-2xl flex flex-col`}
      >
        <div className="flex items-center justify-between px-4 py-3 border-b bg-white">
          <h2 className="font-bold text-slate-800">{title}</h2>
          <button type="button" onClick={onClose} className="text-xl text-slate-400 hover:text-slate-700 p-1" aria-label="Đóng">✕</button>
        </div>
        <div className="flex-1 overflow-y-auto p-4">{children}</div>
      </aside>
    </div>
  );
}
