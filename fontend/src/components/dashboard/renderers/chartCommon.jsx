import { formatFull, formatPercent, formatShort, formatValue } from "@/utils/money";
import { INK, OTHER_COLOR, colorAt, getPalette } from "@/constants/chartPalettes";
import { OTHER_KEY } from "@/utils/chartTransforms";
import { formatPeriod } from "@/constants/chartCatalog";

/**
 * Màu theo thực thể, không theo hạng (dataviz): thứ tự gốc của chuỗi trong dữ liệu quyết định màu, nên lọc / sắp
 * xếp không đổi màu các chuỗi còn lại. Người dùng có thể chọn màu khác (settings.series[key].color = chỉ số bảng màu).
 */
export function colorMap(allSeries, settings, paletteKey) {
  const palette = getPalette(paletteKey);
  const map = {};
  let i = 0;
  for (const s of allSeries) {
    if (map[s.key]) continue;
    const chosen = settings?.series?.[s.key]?.color;
    map[s.key] = Number.isInteger(chosen) ? colorAt(palette, chosen) : colorAt(palette, i);
    i += 1;
  }
  map[OTHER_KEY] = OTHER_COLOR;
  return map;
}

/** Hàm định dạng số trên trục. */
export function axisFormatter(unit, settings, hide) {
  return (v) => {
    if (hide) return "•••";
    if (unit === "PERCENT") return formatPercent(v, { digits: 0 });
    return settings?.numberFormat === "full" ? formatFull(v).replace(" ₫", "") : formatShort(v);
  };
}

/** Hàm định dạng nhãn giá trị. */
export function labelFormatter(unit, settings, hide) {
  return (v) => {
    if (v === null || v === undefined) return "";
    if (hide) return "•••";
    if (unit === "PERCENT") return formatPercent(v);
    return settings?.numberFormat === "full" ? formatFull(v).replace(" ₫", "") : formatShort(v);
  };
}

/** Tooltip: luôn số đầy đủ (FR-006); chuỗi so sánh kèm chênh lệch số tiền và % (US6 #3). */
export function ChartTooltip({ active, payload, label, unit = "VND", hide, compareOf = {}, titleFormatter }) {
  if (!active || !payload || !payload.length) return null;
  const rows = payload.filter((p) => p.value !== null && p.value !== undefined && !String(p.dataKey).endsWith(":cmp"));
  const cmp = Object.fromEntries(payload.filter((p) => String(p.dataKey).endsWith(":cmp")).map((p) => [p.dataKey, p.value]));
  return (
    <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs shadow-lg" style={{ color: INK.primary }}>
      <div className="mb-1 font-semibold">{titleFormatter ? titleFormatter(label) : formatPeriod(label) || label}</div>
      <ul className="space-y-0.5">
        {rows.map((p) => {
          const key = String(p.dataKey);
          const prev = cmp[`${key}:cmp`];
          const delta = prev === null || prev === undefined ? null : Number(p.value) - Number(prev);
          const pct = delta === null || !prev ? null : (delta * 100) / Math.abs(Number(prev));
          return (
            <li key={key} className="flex items-center gap-2">
              <span aria-hidden="true" className="inline-block h-2 w-2 rounded-full" style={{ background: p.color }} />
              <span style={{ color: INK.secondary }}>{p.name}</span>
              <span className="ml-auto font-semibold tabular-nums">{formatValue(p.value, unit, { hide })}</span>
              {delta !== null && (
                <span className="tabular-nums" style={{ color: INK.secondary }}>
                  ({delta >= 0 ? "+" : ""}{formatValue(delta, unit, { hide, short: true })}
                  {pct !== null && !hide ? `, ${pct >= 0 ? "+" : ""}${pct.toFixed(1)}%` : ""})
                </span>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

/** Chú giải dạng HTML: chấm màu + nhãn bằng mực chữ (chữ không mang màu chuỗi). */
export function Legend({ items }) {
  if (!items || items.length < 2) return null;
  return (
    <ul className="mt-1 flex flex-wrap gap-x-3 gap-y-1 text-[11px]" style={{ color: INK.secondary }}>
      {items.map((it) => (
        <li key={it.key} className="flex items-center gap-1.5">
          <span aria-hidden="true" className="inline-block h-2.5 w-2.5 rounded-sm"
            style={{ background: it.color, opacity: it.dashed ? 0.5 : 1 }} />
          <span className="truncate max-w-[12rem]">{it.label}</span>
        </li>
      ))}
    </ul>
  );
}

export const AXIS_PROPS = {
  tick: { fill: INK.muted, fontSize: 11 },
  axisLine: { stroke: INK.axis },
  tickLine: false,
};

export const GRID_PROPS = { stroke: INK.grid, strokeDasharray: "0", vertical: false };
