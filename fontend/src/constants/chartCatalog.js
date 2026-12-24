// 008 FR-010 / FR-011: thư viện biểu đồ. Mỗi mục = tập truy vấn chỉ số (backend MetricRegistry, data-model §4–5)
// + kiểu hiển thị cho phép + thiết lập mặc định. Biểu đồ tự tạo (FR-010a) dùng cùng buildTimeQueries / toSeriesData.

/* ============================== Hằng số chung ============================== */

export const CHART_GROUPS = [
  { key: "cashflow", label: "Dòng tiền" },
  { key: "accounts", label: "Tài khoản & tài sản" },
  { key: "savings", label: "Sổ tiết kiệm" },
  { key: "funds", label: "Quỹ" },
  { key: "loans", label: "Khoản vay" },
  { key: "other", label: "Khác" },
];

export const VISUAL_LABELS = {
  bar: "Cột",
  "stacked-bar": "Cột chồng",
  hbar: "Cột ngang",
  line: "Đường",
  area: "Miền",
  "stacked-area": "Miền chồng",
  pie: "Tròn",
  donut: "Vành khuyên",
  waterfall: "Thác nước",
  heatmap: "Lịch nhiệt",
  table: "Bảng số liệu",
  kpi: "Thẻ số",
  timeline: "Dòng thời gian",
  progress: "Thanh tiến độ",
  note: "Ghi chú",
};

/** FR-022: dữ liệu theo thời gian không có tròn / vành khuyên. */
export const TIME_VISUALS = ["bar", "stacked-bar", "line", "area", "stacked-area", "table"];
export const SHARE_VISUALS = ["donut", "pie", "bar", "hbar", "table"];

export const RANGE_PRESETS = [
  { key: "this-month", label: "Tháng này" },
  { key: "last-3", label: "3 tháng gần nhất" },
  { key: "last-6", label: "6 tháng gần nhất" },
  { key: "last-12", label: "12 tháng gần nhất" },
  { key: "this-year", label: "Năm nay" },
  { key: "last-year", label: "Năm trước" },
  { key: "ytd", label: "Từ đầu năm tới nay" },
];

export const GRANULARITIES = [
  { key: "MONTH", label: "Tháng" },
  { key: "QUARTER", label: "Quý" },
  { key: "YEAR", label: "Năm" },
];

export const MAX_MONTHS_MONTHLY = 36;
export const MAX_MONTHS_COARSE = 120;

/** Nhãn hiển thị chuẩn (data-model §5.2) — dùng đúng trên mọi biểu đồ, thẻ số, tooltip. */
export const METRIC_LABELS = {
  income: "Tiền vào",
  expense: "Tiền ra",
  expense_fixed: "Tiền ra cố định",
  expense_manual: "Tiền ra phát sinh",
  debt_payment: "Trả nợ",
  advance_repay: "Trả tạm ứng",
  allocation: "Tích lũy",
  withdrawal: "Rút từ tiết kiệm / quỹ",
  net_allocation: "Tích lũy ròng",
  remaining: "Còn lại",
  remaining_after_credit: "Còn lại sau mua trả sau",
  allocation_rate: "Tỷ lệ tích lũy",
  keep_rate: "Tỷ lệ giữ lại",
  loan_interest: "Lãi vay đã trả",
  account_flow_in: "Tiền vào tài khoản",
  account_flow_out: "Tiền ra khỏi tài khoản",
  account_balance: "Số dư tài khoản",
  savings_total: "Tổng tiết kiệm",
  balance_total: "Tổng số dư",
  total_assets: "Tổng tài sản",
  total_advance: "Tổng tạm ứng",
  net_worth: "Tài sản ròng",
  fund_balance: "Số dư quỹ",
  fund_total: "Tổng quỹ",
  fund_unallocated: "Phần chưa phân bổ",
  debt_remaining: "Dư nợ",
  current_balance: "Số dư hiện tại",
  savings_detail: "Sổ tiết kiệm",
  fund_current: "Quỹ hiện tại",
  debt_current: "Khoản vay hiện tại",
  savings_due_soon_count: "Số sổ sắp đáo hạn",
  fund_negative_count: "Số quỹ âm",
  maturity_schedule: "Đáo hạn theo tháng",
  expected_interest: "Lãi dự kiến",
  repayment_schedule: "Lịch trả gốc / lãi",
};

/** Loại chỉ số (khớp backend MetricRegistry) — dùng khi danh mục từ server chưa tải xong. */
export const METRIC_KIND = {
  income: "FLOW", expense: "FLOW", expense_fixed: "FLOW", expense_manual: "FLOW", debt_payment: "FLOW",
  advance_repay: "FLOW", allocation: "FLOW", withdrawal: "FLOW", net_allocation: "FLOW", remaining: "FLOW",
  remaining_after_credit: "FLOW", allocation_rate: "FLOW", keep_rate: "FLOW", loan_interest: "FLOW",
  account_flow_in: "FLOW", account_flow_out: "FLOW",
  account_balance: "BALANCE", savings_total: "BALANCE", balance_total: "BALANCE", total_assets: "BALANCE",
  total_advance: "BALANCE", net_worth: "BALANCE", fund_balance: "BALANCE", fund_total: "BALANCE",
  fund_unallocated: "BALANCE", debt_remaining: "BALANCE",
  current_balance: "SNAPSHOT", savings_detail: "SNAPSHOT", fund_current: "SNAPSHOT", debt_current: "SNAPSHOT",
  savings_due_soon_count: "SNAPSHOT", fund_negative_count: "SNAPSHOT",
  maturity_schedule: "SCHEDULE", expected_interest: "SCHEDULE", repayment_schedule: "SCHEDULE",
};

export const METRIC_UNIT = {
  allocation_rate: "PERCENT", keep_rate: "PERCENT", savings_due_soon_count: "COUNT", fund_negative_count: "COUNT",
};

/** "Chiều có lợi" để tô màu thẻ số (data-model §5.1): up = tăng là tốt, down = giảm là tốt. */
export const FAVORABLE = {
  income: "up", allocation: "up", net_allocation: "up", remaining: "up", allocation_rate: "up", keep_rate: "up",
  balance_total: "up", net_worth: "up", savings_total: "up", fund_total: "up", fund_unallocated: "up",
  expense: "down", withdrawal: "down", debt_remaining: "down", fund_negative_count: "down",
  savings_due_soon_count: "neutral",
};

/** Danh sách chỉ số chọn được cho thẻ số (FR-010 mục 30). */
export const KPI_METRICS = [
  "income", "expense", "allocation", "withdrawal", "net_allocation", "remaining", "allocation_rate",
  "balance_total", "net_worth", "savings_total", "fund_total", "fund_unallocated", "debt_remaining",
  "savings_due_soon_count", "fund_negative_count",
];

export const DIMENSION_LABELS = {
  time: "Thời gian", none: "Không nhóm", owner: "Người chi", expense_group: "Nhóm tiền ra", fund: "Quỹ",
  fund_type: "Loại quỹ", account: "Tài khoản", account_type: "Loại tài khoản", bank: "Ngân hàng",
  term: "Kỳ hạn", rate_band: "Mức lãi suất", liability: "Khoản vay", recurring_item: "Khoản cố định",
};

export const OWNER_OPTIONS = [
  { value: "HUSBAND", label: "Chồng" },
  { value: "WIFE", label: "Vợ" },
  { value: "FAMILY", label: "Chung gia đình" },
];

export const EXPENSE_GROUP_OPTIONS = [
  { value: "FIXED", label: "Cố định" },
  { value: "MANUAL", label: "Phát sinh" },
  { value: "DEBT", label: "Trả nợ" },
  { value: "ADVANCE", label: "Trả tạm ứng" },
];

export const ACCOUNT_TYPE_OPTIONS = [
  { value: "CASH", label: "Chi tiêu" }, { value: "BANK", label: "Ngân hàng" }, { value: "SAVINGS", label: "Tiết kiệm" },
  { value: "FUND", label: "Quỹ" }, { value: "ADVANCE", label: "Tạm ứng" }, { value: "SALARY", label: "Lương" },
];

export const FUND_TYPE_OPTIONS = [
  { value: "GENERAL", label: "Chung" }, { value: "YEARLY", label: "Năm" }, { value: "DEBT", label: "Trả nợ" },
  { value: "PARENTS", label: "Bố mẹ" },
];

/* ============================== Thời gian ============================== */

/** Ngày sang tháng YYYY-MM. */
function ym(d) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

/** Dịch tháng đi delta tháng. */
export function shiftMonth(month, delta) {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return ym(d);
}

/** Các tháng từ from đến to. */
export function monthsBetween(from, to) {
  const [fy, fm] = from.split("-").map(Number);
  const [ty, tm] = to.split("-").map(Number);
  return (ty - fy) * 12 + (tm - fm) + 1;
}

/** Tháng hiện tại dạng YYYY-MM. */
export function thisMonth(today = new Date()) {
  return ym(today);
}

/** Khoảng {from, to} (YYYY-MM) từ preset hoặc {from, to} tự chọn. */
export function resolveRange(range, today = new Date()) {
  const now = ym(today);
  if (range && range.from && range.to) return { from: range.from, to: range.to };
  const y = today.getFullYear();
  switch (range?.preset) {
    case "this-month": return { from: now, to: now };
    case "last-3": return { from: shiftMonth(now, -2), to: now };
    case "last-6": return { from: shiftMonth(now, -5), to: now };
    case "this-year": return { from: `${y}-01`, to: `${y}-12` };
    case "last-year": return { from: `${y - 1}-01`, to: `${y - 1}-12` };
    case "ytd": return { from: `${y}-01`, to: now };
    case "last-12":
    default: return { from: shiftMonth(now, -11), to: now };
  }
}

/** Kiểm tra khoảng tự chọn (FR-013); trả thông báo lỗi hoặc null. */
export function validateRange(from, to, granularity = "MONTH") {
  if (!from || !to) return "Chọn đủ tháng bắt đầu và kết thúc";
  if (from > to) return "Tháng bắt đầu không được sau tháng kết thúc";
  const max = granularity === "MONTH" ? MAX_MONTHS_MONTHLY : MAX_MONTHS_COARSE;
  if (monthsBetween(from, to) > max) {
    return granularity === "MONTH" ? `Theo tháng tối đa ${MAX_MONTHS_MONTHLY} tháng` : "Theo quý / năm tối đa 10 năm";
  }
  return null;
}

/** Tên hiển thị của khoảng thời gian. */
export function rangeLabel(range, today = new Date()) {
  if (range?.preset) return RANGE_PRESETS.find((p) => p.key === range.preset)?.label || range.preset;
  const r = resolveRange(range, today);
  return `${formatPeriod(r.from)} – ${formatPeriod(r.to)}`;
}

/** "2026-05" → "T5/2026", "2026-Q2" → "Q2/2026", "2026" → "2026", "2026-05-03" → "3". */
export function formatPeriod(p) {
  if (!p) return "";
  if (/^\d{4}-\d{2}-\d{2}$/.test(p)) return String(Number(p.slice(8)));
  if (/^\d{4}-Q\d$/.test(p)) return `${p.slice(5)}/${p.slice(0, 4)}`;
  if (/^\d{4}-\d{2}$/.test(p)) return `T${Number(p.slice(5))}/${p.slice(0, 4)}`;
  return p;
}

/* ============================== Bộ lọc ============================== */

const FILTER_KEYS = ["owner", "accountIds", "accountTypes", "fundIds", "fundTypes", "expenseGroups", "liabilityIds"];

/** Bộ lọc của ô + bộ lọc chung của trang (trang ghi đè cùng khóa, chỉ trong phiên — FR-024). */
export function mergeFilters(widgetFilters = {}, pageFilters = {}) {
  const out = {};
  for (const k of FILTER_KEYS) {
    const page = pageFilters?.[k];
    const own = widgetFilters?.[k];
    const v = page && page.length ? page : own && own.length ? own : [];
    if (v.length) out[k] = v;
  }
  if (widgetFilters?.includeClosed) out.includeClosed = true;
  return out;
}

/* ============================== Chuẩn hóa dữ liệu ============================== */

/** Khóa duy nhất của một chuỗi số liệu. */
function seriesKey(s) {
  return s.group ? `${s.metric}:${s.group}` : s.metric;
}

/**
 * Kết quả server → dữ liệu chuẩn hóa cho renderer (xem utils/chartTransforms.js).
 * optionalMetrics: chuỗi mặc định ẩn (ví dụ "Rút", "Tích lũy ròng" của biểu đồ 1).
 */
export function toSeriesData(results, { optionalMetrics = [] } = {}) {
  const ok = results.filter((r) => r && r.status === "OK");
  const err = results.find((r) => r && r.status === "ERROR");
  if (!ok.length && err) return { error: err.error };
  const periods = ok.find((r) => Array.isArray(r.periods))?.periods ?? null;
  const series = [];
  const compare = [];
  const notApplied = new Set();
  const missing = new Set();
  let meta = {};
  for (const r of ok) {
    (r.notApplied || []).forEach((x) => notApplied.add(x));
    (r.meta?.missingFilterIds || []).forEach((x) => missing.add(x));
    meta = { ...meta, ...(r.meta || {}) };
    for (const s of r.series || []) {
      series.push({
        key: seriesKey(s),
        metric: s.metric,
        group: s.group,
        label: s.group ? s.label : METRIC_LABELS[s.metric] || s.label,
        values: s.values,
        items: s.items,
        unit: METRIC_UNIT[s.metric] || "VND",
        optional: optionalMetrics.includes(s.metric),
      });
    }
    for (const s of r.compareSeries || []) {
      compare.push({
        key: `${seriesKey(s)}:cmp`,
        baseKey: seriesKey(s),
        metric: s.metric,
        group: s.group,
        label: s.label,
        values: s.values,
        unit: METRIC_UNIT[s.metric] || "VND",
        compare: true,
      });
    }
  }
  return {
    periods,
    series,
    compare,
    notApplied: [...notApplied],
    missingFilterIds: [...missing],
    meta,
    partialError: err ? err.error : null,
  };
}

/* ============================== Dựng truy vấn ============================== */

/**
 * Truy vấn của một biểu đồ theo thời gian / hạng mục. Tối đa 3 chỉ số mỗi truy vấn (backend), nên chia nhóm 3.
 * env = { today, globalRange, pageFilters }.
 */
export function buildTimeQueries({ metrics, groupBy = "time", settings = {}, env = {}, timeBased = true }) {
  const range = timeBased ? resolveRange(env.globalRange || settings.range || { preset: "last-12" }, env.today) : null;
  const filters = mergeFilters(settings.filters, env.pageFilters);
  const qs = [];
  for (let i = 0; i < metrics.length; i += 3) {
    const q = { metrics: metrics.slice(i, i + 3), groupBy: settings.groupBy || groupBy, filters };
    if (timeBased) {
      q.from = range.from;
      q.to = range.to;
      q.granularity = settings.granularity || "MONTH";
      if (settings.compare && settings.compare !== "none") q.compare = settings.compare;
    }
    qs.push(q);
  }
  return qs;
}

/* ============================== Định nghĩa mục ============================== */

/** Tạo mục thư viện cho biểu đồ theo thời gian. */
function timeChart({ key, group, title, description, metrics, optionalMetrics = [], dimensions = ["time"],
  visual = "bar", allowedVisuals = TIME_VISUALS, defaults = {}, drill = "month" }) {
  const all = [...metrics, ...optionalMetrics];
  return {
    key, group, title, description, kind: "time", drill,
    allowedVisuals, dimensions, metrics: all, timeBased: true,
    defaultSettings: { visual, range: { preset: "last-12" }, granularity: "MONTH", showLegend: true, numberFormat: "short", ...defaults },
    build: (settings, env) => buildTimeQueries({ metrics: all, groupBy: defaults.groupBy || "time", settings, env }),
    toData: (results) => toSeriesData(results, { optionalMetrics }),
  };
}

/** Tạo mục thư viện cho biểu đồ cơ cấu. */
function shareChart({ key, group, title, description, metric, dimensions, groupBy, visual = "donut",
  allowedVisuals = SHARE_VISUALS, defaults = {}, drill = null }) {
  return {
    key, group, title, description, kind: "share", drill,
    allowedVisuals, dimensions, metrics: [metric], timeBased: false,
    defaultSettings: { visual, groupBy, showLegend: true, numberFormat: "short", sort: "value-desc", ...defaults },
    build: (settings, env) => buildTimeQueries({ metrics: [metric], groupBy, settings, env, timeBased: false }),
    toData: (results) => toSeriesData(results),
  };
}

/** Thẻ số (FR-010 mục 30, data-model §5.1). */
const kpiChart = {
  key: "kpi", group: "other", title: "Thẻ số", description: "Một con số chính kèm so sánh kỳ trước và xu hướng nhỏ.",
  kind: "kpi", allowedVisuals: ["kpi"], dimensions: [], metrics: [], timeBased: false, drill: null,
  defaultSettings: { visual: "kpi", kpi: { metric: "income", period: "this-month", compareTo: "previous", sparkline: true } },
  build: (settings, env) => {
    const k = settings.kpi || {};
    const metric = k.metric || "income";
    const kind = METRIC_KIND[metric];
    const filters = mergeFilters(settings.filters, env.pageFilters);
    if (kind === "SNAPSHOT") return [{ metrics: [metric], groupBy: "none", filters }];
    const now = thisMonth(env.today);
    const y = (env.today || new Date()).getFullYear();
    const qs = [];
    if (kind === "BALANCE") {
      // Số dư cuối kỳ hiện tại so với cuối kỳ trước (tháng này so với cuối tháng trước).
      const end = k.period === "last-month" ? shiftMonth(now, -1) : now;
      const prev = k.period === "this-year" ? `${y - 1}-12` : shiftMonth(end, -1);
      qs.push({ metrics: [metric], groupBy: "time", from: prev, to: end, granularity: "MONTH", filters });
    } else {
      let from = now; let to = now; let granularity = "MONTH";
      if (k.period === "last-month") { from = shiftMonth(now, -1); to = from; }
      if (k.period === "this-year") { from = `${y}-01`; to = now; granularity = "YEAR"; }
      const q = { metrics: [metric], groupBy: "time", from, to, granularity, filters };
      if (k.compareTo !== "none") q.compare = "PREVIOUS";
      qs.push(q);
    }
    if (k.sparkline !== false) {
      qs.push({ metrics: [metric], groupBy: "time", from: shiftMonth(now, -5), to: now, granularity: "MONTH", filters });
    }
    return qs;
  },
  toData: (results, settings) => {
    const k = settings.kpi || {};
    const metric = k.metric || "income";
    const kind = METRIC_KIND[metric];
    const err = results.find((r) => r?.status === "ERROR");
    if (err && !results.some((r) => r?.status === "OK")) return { error: err.error };
    const main = results[0];
    if (!main || main.status !== "OK") return { error: main?.error };
    const vals = (main.series?.[0]?.values || []).map((v) => (v === null ? null : Number(v)));
    let value = null;
    let previous = null;
    if (kind === "SNAPSHOT") {
      value = vals[0];
    } else if (kind === "BALANCE") {
      value = vals[vals.length - 1];
      previous = vals.length > 1 ? vals[0] : null;
    } else {
      value = vals.reduce((s, v) => (v === null ? s : (s ?? 0) + v), null);
      const cmp = (main.compareSeries?.[0]?.values || []).map((v) => (v === null ? null : Number(v)));
      previous = cmp.length ? cmp.reduce((s, v) => (v === null ? s : (s ?? 0) + v), null) : null;
    }
    const spark = results[1]?.status === "OK" ? (results[1].series?.[0]?.values || []) : null;
    return {
      kpi: {
        metric, label: METRIC_LABELS[metric], unit: METRIC_UNIT[metric] || "VND", value, previous,
        spark, favorable: FAVORABLE[metric] || "up", compare: kind !== "SNAPSHOT" && k.compareTo !== "none",
        // US1 #3: "so với tháng trước" / "so với năm trước" theo kỳ của thẻ (số dư năm nay so với cuối năm trước).
        compareLabel: k.period === "this-year" ? "so với năm trước" : "so với tháng trước",
      },
    };
  },
};

const noteChart = {
  key: "note", group: "other", title: "Ghi chú", description: "Ô văn bản do gia đình tự viết (tối đa 2.000 ký tự).",
  kind: "note", allowedVisuals: ["note"], dimensions: [], metrics: [], timeBased: false, drill: null,
  defaultSettings: { visual: "note", note: "" },
  build: () => [],
  toData: () => ({}),
};

/** Thác nước một tháng: Tiền vào → từng nhóm tiền ra → Tích lũy → Còn lại (FR-010 mục 10). */
const waterfallChart = {
  key: "waterfall_month", group: "cashflow", title: "Thác nước một tháng",
  description: "Tiền vào trừ dần từng nhóm tiền ra và tích lũy để ra số còn lại của tháng.",
  kind: "waterfall", allowedVisuals: ["waterfall", "table"], dimensions: [], metrics: ["income", "expense", "allocation", "remaining"],
  timeBased: true, drill: "month",
  defaultSettings: { visual: "waterfall", range: { preset: "this-month" }, numberFormat: "short" },
  build: (settings, env) => {
    const r = resolveRange(env.globalRange || settings.range || { preset: "this-month" }, env.today);
    const month = r.to;
    const filters = mergeFilters(settings.filters, env.pageFilters);
    return [
      { metrics: ["income", "allocation", "remaining"], groupBy: "time", from: month, to: month, granularity: "MONTH", filters },
      { metrics: ["expense"], groupBy: "expense_group", from: month, to: month, granularity: "MONTH", filters },
    ];
  },
  toData: (results) => {
    const err = results.find((r) => r?.status === "ERROR");
    if (err) return { error: err.error };
    const [a, b] = results;
    const val = (m) => Number(a.series.find((s) => s.metric === m)?.values?.[0] ?? 0);
    const groupVal = (g) => Number(b.series.find((s) => s.group === g)?.values?.[0] ?? 0);
    const month = a.periods?.[0];
    const steps = [
      { key: "income", label: "Tiền vào", value: val("income"), type: "total" },
      { key: "FIXED", label: "Cố định", value: -groupVal("FIXED"), type: "delta" },
      { key: "MANUAL", label: "Phát sinh", value: -groupVal("MANUAL"), type: "delta" },
      { key: "DEBT", label: "Trả nợ", value: -groupVal("DEBT"), type: "delta" },
      { key: "ADVANCE", label: "Trả tạm ứng", value: -groupVal("ADVANCE"), type: "delta" },
      { key: "allocation", label: "Tích lũy", value: -val("allocation"), type: "delta" },
      { key: "remaining", label: "Còn lại", value: val("remaining"), type: "total" },
    ];
    return { waterfall: { month, steps }, periods: a.periods, notApplied: [...(a.notApplied || []), ...(b.notApplied || [])] };
  },
};

/** Lịch nhiệt tiền ra theo ngày trong tháng (FR-010 mục 11). */
const heatmapChart = {
  key: "expense_heatmap", group: "cashflow", title: "Lịch nhiệt tiền ra theo ngày",
  description: "Mỗi ô là một ngày trong tháng; màu càng đậm chi càng nhiều.",
  kind: "heatmap", allowedVisuals: ["heatmap", "table"], dimensions: [], metrics: ["expense"], timeBased: true, drill: "month",
  defaultSettings: { visual: "heatmap", range: { preset: "this-month" } },
  build: (settings, env) => {
    const r = resolveRange(env.globalRange || settings.range || { preset: "this-month" }, env.today);
    return [{ metrics: ["expense"], groupBy: "time", granularity: "DAY", month: r.to,
      filters: mergeFilters(settings.filters, env.pageFilters) }];
  },
  toData: (results) => toSeriesData(results),
};

/** Lịch đáo hạn sổ tiết kiệm (FR-010 mục 19). */
const maturityChart = {
  key: "maturity_timeline", group: "savings", title: "Lịch đáo hạn sổ tiết kiệm",
  description: "Sổ nào đáo hạn tháng nào; sổ còn ≤ 30 ngày được làm nổi bật.",
  kind: "maturity", allowedVisuals: ["timeline", "bar", "table"], dimensions: ["time", "account"],
  metrics: ["maturity_schedule"], timeBased: false, drill: "account",
  defaultSettings: { visual: "timeline", numberFormat: "short" },
  build: (settings, env) => {
    const now = thisMonth(env.today);
    return [{ metrics: ["maturity_schedule"], groupBy: settings.groupBy || "time", from: now, to: shiftMonth(now, 23),
      granularity: "MONTH", filters: mergeFilters(settings.filters, env.pageFilters) }];
  },
  toData: (results) => {
    const d = toSeriesData(results);
    if (d.error) return d;
    const main = d.series.filter((s) => s.group !== "INCOMPLETE");
    const incomplete = d.series.find((s) => s.group === "INCOMPLETE")?.items || [];
    const items = main.flatMap((s) => s.items || []);
    return { ...d, series: main, maturity: { items, incomplete } };
  },
};

/** Thanh tiến độ: mục tiêu quỹ (FR-010 mục 23) hoặc tiến độ trả nợ (mục 26). */
function progressChart({ key, group, title, description, metric, groupBy, mode, drill }) {
  return {
    key, group, title, description, kind: "progress", allowedVisuals: ["progress", "hbar", "table"],
    dimensions: [groupBy], metrics: [metric], timeBased: false, drill,
    defaultSettings: { visual: "progress", groupBy, numberFormat: "short", sort: "value-desc" },
    build: (settings, env) => buildTimeQueries({ metrics: [metric], groupBy, settings, env, timeBased: false }),
    toData: (results) => {
      const d = toSeriesData(results);
      if (d.error) return d;
      const items = d.series.flatMap((s) => s.items || []);
      const rows = mode === "fund"
        ? items.filter((i) => i.id && i.targetAmount).map((i) => ({
          key: i.id, id: i.id, label: i.name, value: Number(i.balance), target: Number(i.targetAmount),
          pct: i.targetAmount ? (Number(i.balance) * 100) / Number(i.targetAmount) : null,
          note: i.balance < 0 ? "Quỹ âm" : i.locked ? "Đang khóa" : null,
          missing: Math.max(0, Number(i.targetAmount) - Number(i.balance)),
        }))
        : items.map((i) => ({
          key: i.id, id: i.id, label: i.name, value: Number(i.paidPrincipal || 0), target: Number(i.principalTotal || 0),
          pct: i.progressPct === null || i.progressPct === undefined ? null : Number(i.progressPct) * (i.progressPct <= 1 ? 100 : 1),
          remaining: Number(i.remaining || 0),
          note: i.displayStatus === "OVERDUE" ? `Quá hạn ${i.overdueDays || 0} ngày` : i.displayStatus === "PAID_OFF" ? "Đã trả xong" : null,
        }));
      return { ...d, progress: { mode, rows } };
    },
  };
}

const CATALOG_LIST = [
  /* ---------- Dòng tiền (FR-010 mục 1–11) ---------- */
  timeChart({
    key: "cashflow_monthly", group: "cashflow", title: "Tiền vào / Tiền ra / Tích lũy / Còn lại",
    description: "Bốn con số của mỗi tháng, khớp tiêu đề trang Chi tiết tháng. Có thể bật thêm Rút và Tích lũy ròng.",
    metrics: ["income", "expense", "allocation", "remaining"], optionalMetrics: ["withdrawal", "net_allocation"],
  }),
  timeChart({
    key: "remaining_monthly", group: "cashflow", title: "Còn lại theo tháng",
    description: "Còn lại = Tiền vào − Tiền ra − Tích lũy; tháng âm tô màu cảnh báo.",
    metrics: ["remaining"], optionalMetrics: ["remaining_after_credit"],
    defaults: { threshold: { op: "lt", value: 0 } },
  }),
  timeChart({
    key: "allocation_rate", group: "cashflow", title: "Tỷ lệ tích lũy",
    description: "Tích lũy ÷ Tiền vào, và (Tích lũy + Còn lại) ÷ Tiền vào, theo kỳ.",
    metrics: ["allocation_rate", "keep_rate"], visual: "line",
  }),
  timeChart({
    key: "expense_mix", group: "cashflow", title: "Cơ cấu tiền ra",
    description: "Tiền ra theo nhóm: cố định, phát sinh, trả nợ, trả tạm ứng.",
    metrics: ["expense"], dimensions: ["expense_group"], visual: "stacked-bar",
    allowedVisuals: [...TIME_VISUALS, "donut", "pie"], defaults: { groupBy: "expense_group" },
  }),
  timeChart({
    key: "expense_by_owner", group: "cashflow", title: "Tiền ra theo người chi",
    description: "Chồng / vợ / chung gia đình theo kỳ.",
    metrics: ["expense"], dimensions: ["owner"], visual: "stacked-bar",
    allowedVisuals: [...TIME_VISUALS, "donut", "pie"], defaults: { groupBy: "owner" },
  }),
  timeChart({
    key: "expense_by_fund", group: "cashflow", title: "Tiền ra theo quỹ",
    description: "Khoản chi gắn từng quỹ; khoản không gắn quỹ nằm ở \"Không gắn quỹ\".",
    metrics: ["expense"], dimensions: ["fund"], visual: "stacked-bar",
    allowedVisuals: [...TIME_VISUALS, "donut", "pie"], defaults: { groupBy: "fund" }, drill: "fund",
  }),
  timeChart({
    key: "top_recurring", group: "cashflow", title: "Khoản cố định chi nhiều nhất",
    description: "Tổng tiền ra của từng khoản cố định trong khoảng.",
    metrics: ["expense_fixed"], dimensions: ["recurring_item"], visual: "hbar",
    allowedVisuals: ["hbar", "bar", "donut", "table"], defaults: { groupBy: "recurring_item", sort: "value-desc", topN: 10 },
  }),
  timeChart({
    key: "income_by_account", group: "cashflow", title: "Tiền vào theo tài khoản nhận",
    description: "Tiền vào của mỗi tài khoản nhận (lương, chi tiêu…).",
    metrics: ["income"], dimensions: ["account"], visual: "stacked-bar",
    allowedVisuals: [...TIME_VISUALS, "donut", "pie"], defaults: { groupBy: "account" }, drill: "account",
  }),
  timeChart({
    key: "cashflow_ytd", group: "cashflow", title: "Dòng tiền lũy kế trong năm",
    description: "Tiền vào, tiền ra cộng dồn từ đầu năm, so với cùng kỳ năm trước.",
    metrics: ["income", "expense"], visual: "line",
    defaults: { range: { preset: "ytd" }, valueMode: "cumulative", compare: "YOY" },
  }),
  waterfallChart,
  heatmapChart,

  /* ---------- Tài khoản & tài sản (mục 12–16) ---------- */
  shareChart({
    key: "balance_by_account", group: "accounts", title: "Số dư theo tài khoản",
    description: "Số dư hiện tại từng tài khoản, khớp trang Tài khoản.",
    metric: "current_balance", groupBy: "account", dimensions: ["account", "account_type"], visual: "hbar",
    drill: "account",
  }),
  shareChart({
    key: "balance_mix_by_type", group: "accounts", title: "Cơ cấu số dư theo loại tài khoản",
    description: "Tỷ trọng chi tiêu / ngân hàng / tiết kiệm / quỹ / tạm ứng / lương.",
    metric: "current_balance", groupBy: "account_type", dimensions: ["account_type"], visual: "donut",
  }),
  timeChart({
    key: "balance_trend", group: "accounts", title: "Biến động số dư cuối tháng",
    description: "Số dư cuối mỗi tháng theo tài khoản hoặc loại; tháng đã chốt lấy đúng số chốt.",
    metrics: ["account_balance"], dimensions: ["time", "account", "account_type"], visual: "line",
    defaults: { groupBy: "account_type" }, drill: "account",
  }),
  timeChart({
    key: "net_worth_trend", group: "accounts", title: "Tài sản ròng theo tháng",
    description: "Tổng tài sản, tạm ứng, dư nợ và tài sản ròng cuối mỗi tháng.",
    metrics: ["total_assets", "total_advance", "net_worth"], optionalMetrics: ["debt_remaining"], visual: "line",
  }),
  timeChart({
    key: "account_inout", group: "accounts", title: "Tiền vào / ra theo tài khoản",
    description: "Tổng tiền vào và ra của từng tài khoản trong khoảng.",
    metrics: ["account_flow_in", "account_flow_out"], dimensions: ["time", "account", "account_type"], visual: "bar",
    defaults: { groupBy: "time" },
  }),

  /* ---------- Sổ tiết kiệm (mục 17–21) ---------- */
  shareChart({
    key: "savings_books", group: "savings", title: "Sổ tiết kiệm",
    description: "Số dư từng sổ và tổng tiền tiết kiệm.",
    metric: "savings_detail", groupBy: "account", dimensions: ["account"], visual: "hbar", drill: "account",
  }),
  timeChart({
    key: "savings_trend", group: "savings", title: "Tổng tiết kiệm theo tháng",
    description: "Tổng số dư các sổ tiết kiệm cuối mỗi tháng.",
    metrics: ["savings_total"], dimensions: ["time", "account"], visual: "area",
  }),
  maturityChart,
  timeChart({
    key: "expected_interest", group: "savings", title: "Lãi dự kiến",
    description: "Lãi dự kiến theo tháng đáo hạn hoặc theo sổ.",
    metrics: ["expected_interest"], dimensions: ["time", "account"], visual: "bar",
    defaults: { range: { preset: "next-12" } }, drill: "account",
  }),
  shareChart({
    key: "savings_allocation", group: "savings", title: "Phân bổ tiết kiệm",
    description: "Tiền tiết kiệm theo ngân hàng, kỳ hạn hoặc mức lãi suất.",
    metric: "savings_detail", groupBy: "bank", dimensions: ["bank", "term", "rate_band"], visual: "donut",
  }),

  /* ---------- Quỹ (mục 22–25) ---------- */
  shareChart({
    key: "fund_balances", group: "funds", title: "Số dư theo quỹ",
    description: "Số dư từng quỹ và phần chưa phân bổ; quỹ âm tô màu cảnh báo.",
    metric: "fund_current", groupBy: "fund", dimensions: ["fund", "fund_type", "account"], visual: "hbar", drill: "fund",
  }),
  progressChart({
    key: "fund_targets", group: "funds", title: "Tiến độ mục tiêu quỹ",
    description: "Các quỹ có mục tiêu: đã có bao nhiêu %, còn thiếu bao nhiêu.",
    metric: "fund_current", groupBy: "fund", mode: "fund", drill: "fund",
  }),
  timeChart({
    key: "fund_trend", group: "funds", title: "Biến động số dư quỹ",
    description: "Số dư cuối mỗi tháng theo quỹ hoặc loại quỹ.",
    metrics: ["fund_balance"], dimensions: ["time", "fund", "fund_type", "account"], visual: "line",
    defaults: { groupBy: "fund_type" }, drill: "fund",
  }),
  timeChart({
    key: "fund_spending", group: "funds", title: "Chi theo quỹ",
    description: "Tiền ra gắn từng quỹ theo kỳ.",
    metrics: ["expense"], dimensions: ["fund"], visual: "stacked-bar",
    allowedVisuals: [...TIME_VISUALS, "donut", "pie"], defaults: { groupBy: "fund", range: { preset: "last-6" } }, drill: "fund",
  }),

  /* ---------- Khoản vay (mục 26–29) ---------- */
  progressChart({
    key: "debt_by_liability", group: "loans", title: "Dư nợ và tiến độ trả",
    description: "Từng khoản vay: đã trả bao nhiêu %, còn nợ bao nhiêu.",
    metric: "debt_current", groupBy: "liability", mode: "debt", drill: "liability",
  }),
  timeChart({
    key: "debt_trend", group: "loans", title: "Tổng dư nợ theo tháng",
    description: "Dư nợ cuối mỗi tháng (tổng hoặc từng khoản vay).",
    metrics: ["debt_remaining"], dimensions: ["time", "liability"], visual: "area", drill: "liability",
  }),
  timeChart({
    key: "repayment_upcoming", group: "loans", title: "Lịch trả nợ sắp tới",
    description: "Gốc và lãi phải trả theo tháng trong 12 tháng tới.",
    metrics: ["repayment_schedule"], dimensions: ["time", "liability"], visual: "stacked-bar",
    defaults: { range: { preset: "next-12" } }, drill: "liability",
  }),
  timeChart({
    key: "interest_paid", group: "loans", title: "Lãi vay đã trả",
    description: "Tiền lãi vay đã trả theo tháng.",
    metrics: ["loan_interest"], visual: "bar",
  }),

  /* ---------- Khác (mục 30–31) ---------- */
  kpiChart,
  noteChart,
];

// "12 tháng tới" cho biểu đồ lịch (đáo hạn, trả nợ).
const baseResolve = resolveRange;
/** Đổi khoảng thời gian ra tháng đầu / cuối, gồm cả "12 tháng tới". */
export function resolveRangeWithFuture(range, today = new Date()) {
  if (range?.preset === "next-12") {
    const now = ym(today);
    return { from: now, to: shiftMonth(now, 11) };
  }
  return baseResolve(range, today);
}

export const CHART_CATALOG = Object.fromEntries(CATALOG_LIST.map((c) => [c.key, c]));
export const CATALOG_KEYS = CATALOG_LIST.map((c) => c.key);

/** Mục thư viện của một ô (catalog hoặc tự tạo). */
export function chartDefinitionOf(widget) {
  if (widget?.chart?.kind === "custom") return customChart(widget.chart.definition);
  return CHART_CATALOG[widget?.chart?.key] || null;
}

/** Biểu đồ tự tạo (FR-010a): ghép 1–3 chỉ số có sẵn + một cách nhóm. */
export function customChart(definition = {}) {
  const metrics = definition.metrics || [];
  const snapshot = metrics.length > 0 && metrics.every((m) => METRIC_KIND[m] === "SNAPSHOT");
  const schedule = metrics.some((m) => METRIC_KIND[m] === "SCHEDULE");
  const groupBy = definition.groupBy || (snapshot ? "none" : "time");
  return {
    key: "custom",
    group: "custom",
    title: definition.name || metrics.map((m) => METRIC_LABELS[m]).join(" + ") || "Biểu đồ tự tạo",
    kind: snapshot ? "share" : "time",
    allowedVisuals: snapshot || groupBy !== "time" ? [...new Set([...TIME_VISUALS, ...SHARE_VISUALS])] : TIME_VISUALS,
    dimensions: [groupBy],
    metrics,
    timeBased: !snapshot,
    drill: groupBy === "time" ? "month" : null,
    defaultSettings: {
      visual: definition.visual || (snapshot ? "donut" : "bar"),
      range: { preset: schedule ? "next-12" : "last-12" },
      granularity: "MONTH",
      showLegend: true,
      numberFormat: "short",
    },
    // Bộ lọc lưu cùng định nghĩa (FR-010a/b) là mặc định; bộ lọc trong Thiết lập của ô ghi đè cùng khóa.
    build: (settings, env) => buildCustomQueries({
      metrics, groupBy, env, snapshot,
      settings: { ...settings, filters: { ...(definition.filters || {}), ...(settings.filters || {}) } },
    }),
    toData: (results) => toSeriesData(results),
  };
}

/** Truy vấn số liệu cho biểu đồ tự tạo. */
export function buildCustomQueries({ metrics, groupBy, settings, env, snapshot }) {
  return buildTimeQueries({ metrics, groupBy, settings: { ...settings, groupBy }, env, timeBased: !snapshot });
}

/** Thiết lập hiệu lực = mặc định của mục + thiết lập đã lưu. */
export function effectiveSettings(def, settings = {}) {
  return { ...(def?.defaultSettings || {}), ...settings };
}

/** Truy vấn của một ô (có xử lý khoảng "12 tháng tới"). */
export function buildWidgetQueries(widget, env) {
  const def = chartDefinitionOf(widget);
  if (!def) return [];
  const settings = effectiveSettings(def, widget.settings);
  const fixedEnv = { ...env };
  const rangeIsFuture = (settings.range?.preset === "next-12");
  if (rangeIsFuture) {
    // Biểu đồ lịch tương lai không theo bộ chọn thời gian chung.
    fixedEnv.globalRange = null;
    const r = resolveRangeWithFuture(settings.range, env.today);
    return def.build({ ...settings, range: r }, fixedEnv);
  }
  if (!def.timeBased) fixedEnv.globalRange = null;
  return def.build(settings, fixedEnv);
}
