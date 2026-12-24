import { Cell, Pie, PieChart as RPieChart, ResponsiveContainer, Tooltip } from "recharts";
import { INK } from "@/constants/chartPalettes";
import { excludeNegativeForPie } from "@/utils/chartTransforms";
import { formatValue } from "@/utils/money";
import { Legend } from "./chartCommon";

/**
 * Tròn / vành khuyên (chỉ cho dữ liệu tỷ trọng — FR-022). Phần âm bị loại khỏi tỷ trọng và ghi chú rõ số tiền
 * (US2 #2). Tối đa 8 lát; phần còn lại đã được gộp thành "Khác" ở chartTransforms.
 */
export default function PieChart({ series, colors, settings, hide, height, onDrill }) {
  const unit = series[0]?.unit || "VND";
  const all = series.map((s) => ({
    key: s.key, group: s.group, label: s.label,
    value: s.values.reduce((a, v) => a + (v === null || v === undefined ? 0 : Number(v)), 0),
  }));
  const { rows, excluded, excludedTotal } = excludeNegativeForPie(all);
  const sum = rows.reduce((a, r) => a + r.value, 0);
  const donut = settings.visual === "donut";

  const TooltipBox = ({ active, payload }) => {
    if (!active || !payload?.length) return null;
    const p = payload[0];
    const pct = sum ? (p.value * 100) / sum : 0;
    return (
      <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs shadow-lg" style={{ color: INK.primary }}>
        <div className="font-semibold">{p.name}</div>
        <div className="tabular-nums">{formatValue(p.value, unit, { hide })} · {pct.toFixed(1)}%</div>
      </div>
    );
  };

  return (
    <div className="flex h-full flex-col">
      <div className="relative shrink-0" style={{ height }}>
        <ResponsiveContainer width="100%" height={height}>
          <RPieChart>
            <Pie data={rows} dataKey="value" nameKey="label" innerRadius={donut ? "55%" : 0} outerRadius="85%"
              paddingAngle={rows.length > 1 ? 1 : 0} stroke={INK.surface} strokeWidth={2} isAnimationActive={false}
              onClick={(e) => onDrill && onDrill({ group: e?.payload?.group, key: e?.payload?.key })}
              cursor={onDrill ? "pointer" : undefined}
              label={settings.showLabels ? ({ percent }) => `${(percent * 100).toFixed(0)}%` : false}
              labelLine={false}>
              {rows.map((r) => <Cell key={r.key} fill={colors[r.key]} />)}
            </Pie>
            <Tooltip content={<TooltipBox />} />
          </RPieChart>
        </ResponsiveContainer>
        {donut && (
          <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center text-center">
            <span className="text-[11px]" style={{ color: INK.muted }}>Tổng</span>
            <span className="text-sm font-bold tabular-nums" style={{ color: INK.primary }}>
              {formatValue(sum, unit, { hide, short: true })}
            </span>
          </div>
        )}
      </div>
      {settings.showLegend !== false && (
        <Legend items={rows.map((r) => ({
          key: r.key, color: colors[r.key],
          label: `${r.label} · ${sum ? ((r.value * 100) / sum).toFixed(0) : 0}%`,
        }))} />
      )}
      {excluded.length > 0 && (
        <p className="mt-1 text-[11px]" style={{ color: INK.secondary }}>
          Không tính vào tỷ trọng {excluded.length} mục âm ({excluded.map((e) => e.label).join(", ")}):{" "}
          <span className="tabular-nums font-medium">{formatValue(excludedTotal, unit, { hide })}</span>
        </p>
      )}
    </div>
  );
}
