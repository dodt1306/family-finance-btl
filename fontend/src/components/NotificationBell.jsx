import { useEffect, useRef, useState } from "react";

/**
 * Chuông thông báo dùng chung: danh sách việc cần làm ngắn gọn; bấm một thông báo để mở chi tiết.
 *
 * notifications: [{
 *   id, icon, title, subtitle?, count?,          // count cộng vào số trên chuông (mặc định 1)
 *   tone?: "amber" | "rose" | "slate",
 *   onOpen: () => void,                          // mở popup chi tiết để xử lý
 * }]
 *
 * Thêm loại thông báo mới chỉ cần thêm phần tử vào mảng (ví dụ: tháng trước chưa chốt sổ, sắp tới kỳ trả nợ).
 */
const TONE = {
  amber: "bg-amber-100 text-amber-700",
  rose: "bg-rose-100 text-rose-700",
  slate: "bg-slate-100 text-slate-600",
};

/** Chuông thông báo và danh sách thông báo. */
export default function NotificationBell({ notifications = [] }) {
  const [open, setOpen] = useState(false);
  const ref = useRef(null);
  const total = notifications.reduce((s, n) => s + (n.count ?? 1), 0);

  useEffect(() => {
    if (!open) return undefined;
    const onDown = (e) => { if (ref.current && !ref.current.contains(e.target)) setOpen(false); };
    const onKey = (e) => { if (e.key === "Escape") setOpen(false); };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  return (
    <div className="relative" ref={ref}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label={total ? `Thông báo: ${total} việc cần xử lý` : "Thông báo"}
        aria-expanded={open}
        title="Thông báo"
        className={`relative p-2 rounded-lg touch-target ${open ? "bg-slate-100" : "hover:bg-slate-100"} text-slate-600`}
      >
        <span className="text-lg leading-none" aria-hidden="true">🔔</span>
        {total > 0 && (
          <span className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-rose-500 text-white text-[10px] font-bold flex items-center justify-center ring-2 ring-white">
            {total > 99 ? "99+" : total}
          </span>
        )}
      </button>

      {open && (
        <div
          role="menu"
          className="absolute right-0 mt-2 w-[min(22rem,calc(100vw-1.5rem))] rounded-xl border border-slate-200 bg-white shadow-xl z-30 overflow-hidden"
        >
          <div className="px-4 py-2.5 border-b text-sm font-semibold text-slate-800">Thông báo</div>
          {notifications.length === 0 ? (
            <p className="px-4 py-6 text-center text-sm text-slate-500">🎉 Không có việc gì cần xử lý.</p>
          ) : (
            <ul className="max-h-[60vh] overflow-y-auto divide-y divide-slate-100">
              {notifications.map((n) => (
                <li key={n.id}>
                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => { setOpen(false); n.onOpen(); }}
                    className="w-full text-left px-4 py-3 hover:bg-slate-50 flex items-start gap-3"
                  >
                    <span className={`h-8 w-8 shrink-0 rounded-full flex items-center justify-center text-base ${TONE[n.tone] || TONE.amber}`} aria-hidden="true">
                      {n.icon}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block text-sm font-medium text-slate-800">{n.title}</span>
                      {n.subtitle && <span className="block text-xs text-slate-500 mt-0.5">{n.subtitle}</span>}
                    </span>
                    <span className="text-slate-300 text-sm self-center" aria-hidden="true">›</span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
