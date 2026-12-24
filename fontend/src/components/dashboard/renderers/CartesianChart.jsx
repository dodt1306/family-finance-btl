import {
  Area, Bar, CartesianGrid, Cell, ComposedChart, LabelList, Line, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from "recharts";
import { INK, getPalette } from "@/constants/chartPalettes";
import { METRIC_LABELS, formatPeriod } from "@/constants/chartCatalog";
import { average, thresholdFlags } from "@/utils/chartTransforms";
import { AXIS_PROPS, ChartTooltip, GRID_PROPS, Legend, axisFormatter, labelFormatter } from "./chartCommon";

/**
 * Cột / cột chồng / cột ngang / đường / miền / miền chồng (FR-021). Một trục giá trị duy nhất (không trục kép).
 * - Theo thời gian: trục X là kỳ; mỗi chuỗi là một đường / cột.
 * - Hạng mục (số liệu hiện tại): trục là tên hạng mục, một chuỗi giá trị.
 * Giá trị âm nằm dưới trục 0; điểm vượt ngưỡng tô màu cảnh báo; chuỗi so sánh vẽ nét đứt.
 */
export default function CartesianChart({ data, series, compare = [], colors, settings, palette, hide, height, onDrill }) {
  const visual = settings.visual || "bar";
  const unit = series[0]?.unit || "VND";
  const pal = getPalette(palette);
  const hasPeriods = Array.isArray(data.periods);
  const horizontal = visual === "hbar";
  const stacked = visual === "stacked-bar" || visual === "stacked-area";

  // Hàng dữ liệu cho recharts.
  let rows;
  let catKey;
  let drawn;
  if (hasPeriods) {
    catKey = "period";
    rows = data.periods.map((p, i) => {
      const r = { period: p };
      for (const s of series) r[s.key] = s.values[i];
      for (const c of compare) r[c.key] = c.values[i];
      return r;
    });
    drawn = series;
  } else {
    catKey = "label";
    rows = series.map((s) => ({ label: s.label, key: s.key, group: s.group, value: s.values[0] }));
    drawn = [{ key: "value", label: METRIC_LABELS[series[0]?.metric] || settings.title || "Giá trị", unit, single: true }];
  }

  const valueFmt = axisFormatter(unit, settings, hide);
  const catFmt = hasPeriods ? formatPeriod : (v) => (String(v).length > 22 ? `${String(v).slice(0, 21)}…` : v);
  const firstValues = hasPeriods ? (series[0]?.values || []) : rows.map((r) => r.value);
  // Ngưỡng cảnh báo áp cho chuỗi người dùng chọn (mặc định chuỗi hiện đầu tiên) — US6 #5.
  const thresholdKey = hasPeriods
    ? (series.find((s) => s.key === settings.threshold?.seriesKey) || series[0])?.key
    : "value";
  const thresholdValues = hasPeriods ? (series.find((s) => s.key === thresholdKey)?.values || []) : firstValues;
  const flags = thresholdFlags(thresholdValues, settings.threshold);
  const anyFlag = flags.some(Boolean);
  const refs = (settings.referenceLines || []).map((r, i) => {
    if (r.type === "average") {
      const avg = average(firstValues);
      return avg === null ? null : { key: `avg${i}`, y: avg, label: `Trung bình ${labelFormatter(unit, settings, hide)(avg)}` };
    }
    if (r.type === "fixed" && r.value !== "" && r.value !== null && r.value !== undefined) {
      return { key: `fix${i}`, y: Number(r.value), label: r.label || labelFormatter(unit, settings, hide)(Number(r.value)) };
    }
    return null;
  }).filter(Boolean);

  const click = (entry) => {
    if (!onDrill || !entry) return;
    const payload = entry.payload || entry;
    if (hasPeriods) onDrill({ period: payload.period });
    else onDrill({ group: payload.group, key: payload.key });
  };

  // Biểu đồ hạng mục một chuỗi: một màu (màu đầu bảng, hoặc màu người dùng chọn cho chỉ số) — màu không mã hóa hạng mục.
  const singleColor = Number.isInteger(settings.series?.single?.color) ? pal.colors[settings.series.single.color] : pal.colors[0];
  const colorOf = (s) => (s.single ? singleColor : colors[s.key]);
  const legendItems = hasPeriods
    ? [...series.map((s) => ({ key: s.key, label: s.label, color: colors[s.key] })),
      ...compare.map((c) => ({ key: c.key, label: c.label, color: colors[c.baseKey], dashed: true }))]
    : [];

  const valueAxis = (
    <YAxis
      {...AXIS_PROPS}
      type="number"
      tickFormatter={valueFmt}
      width={horizontal ? undefined : 56}
      {...(horizontal ? { hide: false } : {})}
    />
  );

  const marks = [];
  drawn.forEach((s, idx) => {
    const color = colorOf(s);
    const name = s.label;
    const common = { dataKey: s.key, name, isAnimationActive: false };
    const labels = settings.showLabels ? (
      <LabelList dataKey={s.key} position={horizontal ? "right" : "top"} formatter={labelFormatter(unit, settings, hide)}
        style={{ fill: INK.secondary, fontSize: 10 }} />
    ) : null;
    const isTarget = s.key === thresholdKey && anyFlag;
    // Đường / miền: điểm vượt ngưỡng vẽ chấm lớn màu cảnh báo.
    const warnDot = (base) => (props) => {
      const { cx, cy, index } = props;
      if (cx === null || cx === undefined || cy === null || cy === undefined) return <g key={`d${index}`} />;
      if (flags[index]) {
        return <circle key={`d${index}`} cx={cx} cy={cy} r={5} fill={pal.warning} stroke={INK.surface} strokeWidth={2} />;
      }
      return base ? <circle key={`d${index}`} cx={cx} cy={cy} r={3} fill={color} stroke={INK.surface} strokeWidth={2} /> : <g key={`d${index}`} />;
    };
    if (visual === "line") {
      marks.push(<Line key={s.key} {...common} type="monotone" stroke={color} strokeWidth={2}
        dot={isTarget ? warnDot(true) : { r: 3, fill: color, stroke: INK.surface, strokeWidth: 2 }}
        activeDot={{ r: 5, onClick: (_, e) => click(e) }} connectNulls={false}>{labels}</Line>);
    } else if (visual === "area" || visual === "stacked-area") {
      marks.push(<Area key={s.key} {...common} type="monotone" stroke={color} strokeWidth={2} fill={color} fillOpacity={0.18}
        stackId={stacked ? "s" : undefined} dot={isTarget ? warnDot(false) : false} activeDot={{ r: 5 }}>{labels}</Area>);
    } else {
      marks.push(
        <Bar key={s.key} {...common} fill={color} stackId={stacked ? "s" : undefined} maxBarSize={36} radius={stacked ? 0 : [4, 4, 0, 0]}
          stroke={INK.surface} strokeWidth={stacked ? 1 : 0} onClick={click} cursor={onDrill ? "pointer" : undefined}>
          {(idx === 0 || isTarget) && rows.map((r, i) => {
            const v = hasPeriods ? r[s.key] : r.value;
            const fill = isTarget && flags[i] ? pal.warning : (v < 0 && !stacked ? pal.negative : color);
            return <Cell key={i} fill={fill} />;
          })}
          {labels}
        </Bar>,
      );
    }
  });
  compare.forEach((c) => {
    marks.push(<Line key={c.key} dataKey={c.key} name={c.label} stroke={colors[c.baseKey]} strokeWidth={2} strokeDasharray="5 4"
      dot={false} isAnimationActive={false} />);
  });

  return (
    <div className="flex h-full flex-col">
      <div className="shrink-0" style={{ height }}>
        <ResponsiveContainer width="100%" height={height}>
          <ComposedChart data={rows} layout={horizontal ? "vertical" : "horizontal"} margin={{ top: 12, right: 12, left: 0, bottom: 0 }}>
            <CartesianGrid {...GRID_PROPS} vertical={horizontal} horizontal={!horizontal} />
            {horizontal ? (
              <>
                <XAxis {...AXIS_PROPS} type="number" tickFormatter={valueFmt} />
                <YAxis {...AXIS_PROPS} type="category" dataKey={catKey} tickFormatter={catFmt} width={150} interval={0} />
              </>
            ) : (
              <>
                <XAxis {...AXIS_PROPS} dataKey={catKey} tickFormatter={catFmt} minTickGap={8} />
                {valueAxis}
              </>
            )}
            <ReferenceLine {...(horizontal ? { x: 0 } : { y: 0 })} stroke={INK.axis} />
            {refs.map((r) => (
              <ReferenceLine key={r.key} {...(horizontal ? { x: r.y } : { y: r.y })} stroke={INK.secondary} strokeDasharray="4 4"
                label={{ value: r.label, position: "insideTopRight", fill: INK.secondary, fontSize: 10 }} />
            ))}
            <Tooltip
              cursor={{ fill: "rgba(11,11,11,0.04)", stroke: INK.axis }}
              content={<ChartTooltip unit={unit} hide={hide} titleFormatter={hasPeriods ? formatPeriod : (v) => v} />}
            />
            {marks}
          </ComposedChart>
        </ResponsiveContainer>
      </div>
      {settings.showLegend !== false && <Legend items={legendItems} />}
    </div>
  );
}
