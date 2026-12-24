import { Bar, CartesianGrid, Cell, ComposedChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { INK, getPalette } from "@/constants/chartPalettes";
import { formatPeriod } from "@/constants/chartCatalog";
import { formatValue } from "@/utils/money";
import { AXIS_PROPS, GRID_PROPS, axisFormatter } from "./chartCommon";

/**
 * Thác nước một tháng (FR-010 mục 10): cột chồng có phần đế trong suốt. Cột "Tiền vào" và "Còn lại" là tổng;
 * các bước ở giữa là phần trừ đi. Cột âm dùng màu "âm".
 */
export default function WaterfallChart({ waterfall, settings, palette, hide, height, onDrill }) {
  const pal = getPalette(palette);
  let running = 0;
  const rows = waterfall.steps.map((s) => {
    if (s.type === "total") {
      running = s.value;
      return { ...s, base: Math.min(0, s.value), bar: Math.abs(s.value), end: s.value };
    }
    const start = running;
    running += s.value;
    return { ...s, base: Math.min(start, running), bar: Math.abs(s.value), end: running };
  });
  const fill = (r) => {
    if (r.type === "total") return r.value < 0 ? pal.negative : pal.colors[0];
    return pal.colors[1];
  };
  const fmt = axisFormatter("VND", settings, hide);
  const TooltipBox = ({ active, payload }) => {
    if (!active || !payload?.length) return null;
    const r = payload[0].payload;
    return (
      <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs shadow-lg" style={{ color: INK.primary }}>
        <div className="font-semibold">{r.label}</div>
        <div className="tabular-nums">{formatValue(r.value, "VND", { hide })}</div>
        {r.type === "delta" && <div style={{ color: INK.secondary }}>Còn sau bước này: {formatValue(r.end, "VND", { hide })}</div>}
      </div>
    );
  };
  return (
    <div className="flex h-full flex-col">
      <p className="text-[11px]" style={{ color: INK.muted }}>Tháng {formatPeriod(waterfall.month)}</p>
      <div className="shrink-0" style={{ height }}>
        <ResponsiveContainer width="100%" height={height}>
          <ComposedChart data={rows} margin={{ top: 12, right: 8, left: 0, bottom: 0 }}
            onClick={() => onDrill && onDrill({ period: waterfall.month })}>
            <CartesianGrid {...GRID_PROPS} />
            <XAxis {...AXIS_PROPS} dataKey="label" interval={0} tick={{ ...AXIS_PROPS.tick, fontSize: 10 }} />
            <YAxis {...AXIS_PROPS} tickFormatter={fmt} width={56} />
            <ReferenceLine y={0} stroke={INK.axis} />
            <Tooltip content={<TooltipBox />} cursor={{ fill: "rgba(11,11,11,0.04)" }} />
            <Bar dataKey="base" stackId="w" fill="transparent" isAnimationActive={false} />
            <Bar dataKey="bar" stackId="w" radius={[4, 4, 0, 0]} maxBarSize={44} isAnimationActive={false}
              cursor={onDrill ? "pointer" : undefined}>
              {rows.map((r) => <Cell key={r.key} fill={fill(r)} />)}
            </Bar>
          </ComposedChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}
