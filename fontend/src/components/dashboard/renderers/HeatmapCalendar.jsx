import { INK } from "@/constants/chartPalettes";
import { formatValue } from "@/utils/money";

// Thang tuần tự một màu (xanh dương, nhạt → đậm), bước đầu đủ tương phản với nền (dataviz palette, step 250+).
const STEPS = ["#86b6ef", "#5598e7", "#2a78d6", "#1c5cab", "#104281"];
const DOW = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"];

/**
 * Lịch nhiệt tiền ra theo ngày (FR-010 mục 11): lưới 7 cột theo tuần, 5 mức màu theo tiền ra; ngày 0 màu mờ.
 * Mỗi ô có title + aria-label với số đầy đủ.
 */
export default function HeatmapCalendar({ data, series, hide, onDrill }) {
  const days = data.periods || [];
  const values = series[0]?.values || [];
  if (!days.length) return null;
  const max = Math.max(0, ...values.map((v) => Number(v || 0)));
  const level = (v) => {
    const n = Number(v || 0);
    if (n <= 0 || max <= 0) return -1;
    return Math.min(4, Math.floor((n / max) * 5 - 1e-9));
  };
  const first = new Date(`${days[0]}T00:00:00`);
  const offset = (first.getDay() + 6) % 7; // Thứ 2 = 0
  const cells = [...Array(offset).fill(null), ...days.map((d, i) => ({ d, v: values[i] }))];
  const month = days[0].slice(0, 7);
  return (
    <div className="flex h-full flex-col">
      <div className="grid grid-cols-7 gap-1 text-center text-[10px]" style={{ color: INK.muted }}>
        {DOW.map((d) => <div key={d}>{d}</div>)}
      </div>
      <div className="mt-1 grid flex-1 grid-cols-7 gap-1">
        {cells.map((c, i) => {
          if (!c) return <div key={`e${i}`} />;
          const lv = level(c.v);
          const bg = lv < 0 ? "#f0efec" : STEPS[lv];
          const text = lv >= 2 ? "#ffffff" : INK.primary;
          const label = `Ngày ${Number(c.d.slice(8))}: ${formatValue(c.v, "VND", { hide })}`;
          return (
            <button key={c.d} type="button" title={label} aria-label={label}
              onClick={() => onDrill && onDrill({ period: month })}
              className="min-h-[1.75rem] rounded-md text-[10px] font-medium leading-none focus:outline-none focus:ring-2 focus:ring-indigo-500"
              style={{ background: bg, color: text }}>
              {Number(c.d.slice(8))}
            </button>
          );
        })}
      </div>
      <div className="mt-2 flex items-center gap-1 text-[10px]" style={{ color: INK.muted }}>
        <span>Ít</span>
        <span className="h-2.5 w-4 rounded-sm" style={{ background: "#f0efec" }} />
        {STEPS.map((s) => <span key={s} className="h-2.5 w-4 rounded-sm" style={{ background: s }} />)}
        <span>Nhiều</span>
        <span className="ml-auto tabular-nums">Cao nhất {formatValue(max, "VND", { hide, short: true })}</span>
      </div>
    </div>
  );
}
