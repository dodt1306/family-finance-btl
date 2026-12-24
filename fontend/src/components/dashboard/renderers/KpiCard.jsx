import { INK, getPalette } from "@/constants/chartPalettes";
import { formatPercent, formatValue } from "@/utils/money";

/**
 * Thẻ số (FR-010 mục 30, data-model §5.1): số chính, so với kỳ trước (màu theo "chiều có lợi", kèm mũi tên + chữ
 * nên không chỉ dựa vào màu), sparkline 6 kỳ.
 */
export default function KpiCard({ kpi, palette, hide }) {
  const pal = getPalette(palette);
  const { value, previous, unit, favorable, compare, spark, label, compareLabel } = kpi;
  let delta = null;
  let pct = null;
  if (compare && previous !== null && previous !== undefined && value !== null && value !== undefined) {
    delta = Number(value) - Number(previous);
    pct = previous ? (delta * 100) / Math.abs(Number(previous)) : null;
  }
  const good = delta === null || favorable === "neutral" ? null : favorable === "down" ? delta < 0 : delta > 0;
  const tone = good === null || delta === 0 ? INK.secondary : good ? pal.positive : pal.negative;
  const arrow = delta === null || delta === 0 ? "→" : delta > 0 ? "▲" : "▼";
  const deltaText = delta === null ? null
    : unit === "PERCENT"
      ? `${delta >= 0 ? "+" : ""}${formatPercent(delta)} điểm`
      : pct !== null ? `${pct >= 0 ? "+" : ""}${pct.toFixed(1)}%` : formatValue(delta, unit, { hide, short: true });

  return (
    <div className="flex h-full flex-col justify-between gap-2">
      <div>
        <div className="sr-only">{label}</div>
        <div className="text-2xl font-bold tabular-nums leading-tight" style={{ color: INK.primary }}>
          {formatValue(value, unit, { hide })}
        </div>
        {deltaText && (
          <div className="mt-1 flex items-center gap-1 text-xs font-medium" style={{ color: tone }}>
            <span aria-hidden="true">{arrow}</span>
            <span>{deltaText} {compareLabel || "so với kỳ trước"}</span>
            {good !== null && delta !== 0 && <span className="sr-only">{good ? "(tốt)" : "(xấu)"}</span>}
          </div>
        )}
      </div>
      {spark && spark.length > 1 && <Sparkline values={spark} color={pal.colors[0]} />}
    </div>
  );
}

/** Đường xu hướng nhỏ trong thẻ số. */
function Sparkline({ values, color }) {
  const nums = values.map((v) => (v === null || v === undefined ? null : Number(v)));
  const valid = nums.filter((v) => v !== null);
  if (valid.length < 2) return null;
  const min = Math.min(...valid);
  const max = Math.max(...valid);
  const w = 120;
  const h = 28;
  const step = w / (nums.length - 1);
  const y = (v) => (max === min ? h / 2 : h - 2 - ((v - min) / (max - min)) * (h - 4));
  const pts = nums.map((v, i) => (v === null ? null : `${(i * step).toFixed(1)},${y(v).toFixed(1)}`)).filter(Boolean);
  const last = nums[nums.length - 1];
  return (
    <svg viewBox={`0 0 ${w} ${h}`} className="h-7 w-full" preserveAspectRatio="none" aria-hidden="true">
      <polyline points={pts.join(" ")} fill="none" stroke={color} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round"
        vectorEffect="non-scaling-stroke" />
      {last !== null && <circle cx={w} cy={y(last)} r="2.5" fill={color} />}
    </svg>
  );
}
