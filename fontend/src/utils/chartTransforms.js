// 008 research R10: các biến đổi chỉ ở client trên dữ liệu đã nhận (nhỏ: ≤ 36 kỳ × ≤ 30 nhóm).
// Đổi các tùy chọn này không gọi lại server, nên xem trước tức thì (SC-003).
//
// Dữ liệu chuẩn hóa (từ chartCatalog.toChartData):
//   { periods: string[] | null, series: Series[], compare: Series[], items, notApplied, meta }
//   Series = { key, metric, group, label, values: (number|null)[], unit, optional? }
// periods = null với số liệu "hiện tại": mỗi series có đúng một giá trị (một hạng mục).

export const OTHER_KEY = "__other__";
export const OTHER_LABEL = "Khác";
/** Tối đa 8 màu phân loại: từ chuỗi / lát thứ 9 trở đi gộp vào "Khác" (không sinh màu mới). */
export const MAX_CATEGORICAL = 8;
/** Quá nhiều mục mà người dùng chưa đặt Top N: tự gộp để biểu đồ vẫn đọc được (Edge Cases). */
export const AUTO_TOPN_THRESHOLD = 30;

/** Giá trị trống tính là 0. */
const n = (v) => (v === null || v === undefined || Number.isNaN(v) ? 0 : Number(v));

/** Tổng các giá trị của chuỗi. */
export function total(series) {
  return series.values.reduce((s, v) => s + n(v), 0);
}

/** Ẩn / hiện chuỗi theo settings.series[key].visible (chuỗi optional mặc định ẩn). */
export function visibleSeries(series, settingsSeries = {}) {
  return series.filter((s) => {
    const st = settingsSeries[s.key];
    if (st && typeof st.visible === "boolean") return st.visible;
    return !s.optional;
  });
}

/** Lũy kế theo kỳ (null giữ nguyên null). */
export function toCumulative(series) {
  return series.map((s) => {
    let acc = 0;
    return { ...s, values: s.values.map((v) => (v === null || v === undefined ? null : (acc += Number(v)))) };
  });
}

/** Tỷ trọng % trong mỗi kỳ (theo thời gian) hoặc trên tổng (hạng mục). Chỉ tính phần dương. */
export function toPercentShare(series, hasPeriods) {
  if (!series.length) return series;
  if (!hasPeriods) {
    const sum = series.reduce((s, x) => s + Math.max(0, n(x.values[0])), 0);
    return series.map((x) => ({ ...x, unit: "PERCENT", values: [sum ? (Math.max(0, n(x.values[0])) * 100) / sum : null] }));
  }
  const len = series[0].values.length;
  const sums = Array.from({ length: len }, (_, i) => series.reduce((s, x) => s + Math.max(0, n(x.values[i])), 0));
  return series.map((x) => ({
    ...x,
    unit: "PERCENT",
    values: x.values.map((v, i) => (sums[i] ? (Math.max(0, n(v)) * 100) / sums[i] : null)),
  }));
}

/** Sắp xếp chuỗi / hạng mục: value-desc | value-asc | name | none. */
export function sortSeries(series, mode) {
  if (!mode || mode === "none") return series;
  const copy = [...series];
  if (mode === "name") return copy.sort((a, b) => String(a.label).localeCompare(String(b.label), "vi"));
  const dir = mode === "value-asc" ? 1 : -1;
  return copy.sort((a, b) => dir * (total(a) - total(b)));
}

/**
 * Giữ topN chuỗi lớn nhất (theo |tổng|), gộp phần còn lại thành "Khác". topN null: chỉ gộp khi vượt giới hạn
 * màu (MAX_CATEGORICAL) hoặc vượt AUTO_TOPN_THRESHOLD.
 */
export function topNWithOther(series, topN, { categorical = true } = {}) {
  let limit = topN ?? null;
  if (limit === null && series.length > AUTO_TOPN_THRESHOLD) limit = 10;
  if (categorical) {
    const capped = MAX_CATEGORICAL - 1;
    if (series.length > MAX_CATEGORICAL && (limit === null || limit > capped)) limit = capped;
  }
  if (limit === null || series.length <= limit + 1) return series;
  const ranked = [...series].sort((a, b) => Math.abs(total(b)) - Math.abs(total(a)));
  const keep = new Set(ranked.slice(0, limit).map((s) => s.key));
  const kept = series.filter((s) => keep.has(s.key));
  const rest = series.filter((s) => !keep.has(s.key));
  const len = series[0].values.length;
  const other = {
    key: OTHER_KEY,
    metric: series[0].metric,
    group: OTHER_KEY,
    label: `${OTHER_LABEL} (${rest.length})`,
    unit: series[0].unit,
    values: Array.from({ length: len }, (_, i) => {
      const vals = rest.map((s) => s.values[i]);
      return vals.every((v) => v === null || v === undefined) ? null : vals.reduce((s, v) => s + n(v), 0);
    }),
    items: rest.flatMap((s) => s.items || []),
    mergedLabels: rest.map((s) => s.label),
  };
  return [...kept, other];
}

/** Trung bình các giá trị khác null. */
export function average(values) {
  const v = values.filter((x) => x !== null && x !== undefined);
  return v.length ? v.reduce((s, x) => s + Number(x), 0) / v.length : null;
}

/** Cờ cảnh báo theo ngưỡng cho từng điểm: { op: "gt" | "lt", value }. */
export function thresholdFlags(values, threshold) {
  if (!threshold || threshold.value === null || threshold.value === undefined || threshold.value === "") {
    return values.map(() => false);
  }
  const t = Number(threshold.value);
  return values.map((v) => {
    if (v === null || v === undefined) return false;
    return threshold.op === "lt" ? Number(v) < t : Number(v) > t;
  });
}

/**
 * Dạng tròn / vành khuyên: loại phần âm khỏi tỷ trọng và trả lại để ghi chú (US2 #2).
 * rows = [{ key, label, value }].
 */
export function excludeNegativeForPie(rows) {
  const positive = rows.filter((r) => n(r.value) > 0);
  const excluded = rows.filter((r) => n(r.value) < 0);
  return { rows: positive, excluded, excludedTotal: excluded.reduce((s, r) => s + n(r.value), 0) };
}

/** Hạng mục (mỗi chuỗi một giá trị, hoặc tổng theo kỳ) → [{ key, label, value, items }]. */
export function toCategoryRows(series) {
  return series.map((s) => ({ key: s.key, label: s.label, value: total(s), items: s.items, group: s.group }));
}

/**
 * Áp các tùy chọn client theo đúng thứ tự: ẩn / hiện → chế độ giá trị → sắp xếp → Top N.
 * Trả { series, compare } đã biến đổi.
 */
export function applyClientTransforms(data, settings = {}, { categorical = true } = {}) {
  const hasPeriods = Array.isArray(data.periods);
  let series = visibleSeries(data.series || [], settings.series);
  let compare = (data.compare || []).filter((c) => series.some((s) => s.key === c.baseKey));
  if (settings.valueMode === "cumulative" && hasPeriods) {
    series = toCumulative(series);
    compare = toCumulative(compare);
  } else if (settings.valueMode === "percent") {
    series = toPercentShare(series, hasPeriods);
    compare = [];
  }
  series = sortSeries(series, settings.sort);
  series = topNWithOther(series, settings.topN ?? null, { categorical });
  return { series, compare };
}
