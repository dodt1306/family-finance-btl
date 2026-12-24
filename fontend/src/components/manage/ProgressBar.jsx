const TONES = {
  brand: "bg-indigo-500",
  positive: "bg-emerald-500",
  warning: "bg-amber-500",
  danger: "bg-rose-500",
};

/** Thanh tiến độ: value 0..1 (vượt 1 vẫn hiện đầy). */
export default function ProgressBar({ value, tone = "brand", label, showPct = true }) {
  const v = Math.max(0, Number(value) || 0);
  const pct = Math.min(1, v);
  const text = `${(v * 100).toLocaleString("vi-VN", { maximumFractionDigits: v < 0.1 ? 2 : 1 })}%`;
  return (
    <div className="min-w-0">
      {(label || showPct) && (
        <div className="mb-1 flex items-center justify-between gap-2 text-xs text-slate-500">
          <span className="truncate">{label}</span>
          {showPct && <span className="tabular-nums font-medium text-slate-700">{text}</span>}
        </div>
      )}
      <div className="h-2 overflow-hidden rounded-full bg-slate-100" role="progressbar"
        aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(pct * 100)} aria-label={label || "Tiến độ"}>
        <div className={`h-full rounded-full ${TONES[tone] || TONES.brand}`} style={{ width: `${pct * 100}%` }} />
      </div>
    </div>
  );
}
