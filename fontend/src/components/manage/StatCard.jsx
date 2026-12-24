import { Info } from "lucide-react";

const TONES = {
  neutral: "text-slate-900",
  positive: "text-emerald-700",
  warning: "text-amber-700",
  danger: "text-rose-700",
  brand: "text-indigo-700",
};

const ICON_TONES = {
  neutral: "bg-slate-100 text-slate-600",
  positive: "bg-emerald-50 text-emerald-600",
  warning: "bg-amber-50 text-amber-600",
  danger: "bg-rose-50 text-rose-600",
  brand: "bg-indigo-50 text-indigo-600",
};

/**
 * Thẻ số liệu tổng quan (gọn): icon nhỏ + nhãn, giá trị, chú thích phụ.
 * info: giải thích ngắn, chỉ hiện khi di chuột / focus vào icon (i) ở góc thẻ.
 */
export default function StatCard({ label, value, hint, info, icon: Icon, tone = "neutral" }) {
  return (
    <div className="min-w-0 rounded-xl border border-slate-200 bg-white px-3 py-2.5 shadow-sm">
      <div className="flex items-center gap-1.5">
        {Icon && (
          <span className={`shrink-0 rounded-md p-1 ${ICON_TONES[tone] || ICON_TONES.neutral}`} aria-hidden="true">
            <Icon className="h-3.5 w-3.5" />
          </span>
        )}
        <p className="min-w-0 flex-1 truncate text-xs font-medium text-slate-500">{label}</p>
        {info && (
          <span className="group relative shrink-0">
            <button type="button" aria-label={info}
              className="flex rounded-full text-slate-400 hover:text-slate-600 focus:text-slate-600 focus:outline-none">
              <Info className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
            <span role="tooltip"
              className="pointer-events-none absolute right-0 top-full z-30 mt-1.5 w-max max-w-[12rem] rounded-lg bg-slate-800 px-2.5 py-1.5 text-[11px] font-normal leading-snug text-white opacity-0 shadow-lg transition-opacity group-hover:opacity-100 group-focus-within:opacity-100">
              {info}
            </span>
          </span>
        )}
      </div>
      <div className={`mt-1 text-base font-semibold leading-tight break-words tabular-nums ${TONES[tone] || TONES.neutral}`}>
        {value}
      </div>
      {hint && <p className="mt-0.5 truncate text-[11px] text-slate-500" title={typeof hint === "string" ? hint : undefined}>{hint}</p>}
    </div>
  );
}
