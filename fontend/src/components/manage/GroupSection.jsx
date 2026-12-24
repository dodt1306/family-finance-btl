import { useState } from "react";
import { ChevronDown } from "lucide-react";

/**
 * Nhóm thu gọn được: tiêu đề + phụ đề + giá trị tổng bên phải.
 * alignActions: các dòng con có nút ⋮ ở cuối -> chừa đúng chỗ đó để tổng nhóm thẳng cột với số tiền từng dòng.
 */
export default function GroupSection({ title, subtitle, right, defaultOpen = true, alignActions = false, children }) {
  const [open, setOpen] = useState(defaultOpen);
  return (
    <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
        className="flex w-full items-center gap-3 px-4 py-3 text-left hover:bg-slate-50"
      >
        <ChevronDown className={`h-4 w-4 shrink-0 text-slate-400 transition-transform ${open ? "" : "-rotate-90"}`} aria-hidden="true" />
        <div className="min-w-0 flex-1">
          <h2 className="truncate font-semibold text-slate-800">{title}</h2>
          {subtitle && <p className="text-xs text-slate-500">{subtitle}</p>}
        </div>
        {right && <div className="shrink-0 text-right">{right}</div>}
        {alignActions && <span className="w-7 shrink-0" aria-hidden="true" />}
      </button>
      {open && <div className="border-t border-slate-100">{children}</div>}
    </section>
  );
}
