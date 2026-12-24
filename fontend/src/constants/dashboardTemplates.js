// 008 FR-019–FR-020, FR-033: cấu hình mặc định và 4 mẫu dựng sẵn. File này là nơi DUY NHẤT định nghĩa cấu hình
// mặc định (T022).

/** Mã ngẫu nhiên cho trang / ô. */
export function newId(prefix) {
  return `${prefix}_${Math.random().toString(36).slice(2, 9)}${Date.now().toString(36).slice(-3)}`;
}

/** Ô từ một mục thư viện. */
export function catalogWidget(key, w = 6, h = "M", settings = {}) {
  return { id: newId("w"), chart: { kind: "catalog", key }, w, h, collapsed: false, settings };
}

/** Ô thẻ số của một chỉ số. */
export function kpiWidget(metric, period = "this-month") {
  return catalogWidget("kpi", 3, "S", { kpi: { metric, period, compareTo: "previous", sparkline: true } });
}

/** Mẫu: tên + hàm sinh danh sách ô (id mới mỗi lần dùng). */
export const TEMPLATES = [
  {
    key: "overview",
    name: "Tổng quan",
    description: "Thẻ số tháng này, dòng tiền 12 tháng, số dư tài khoản, sổ tiết kiệm và quỹ.",
    widgets: () => [
      kpiWidget("income"),
      kpiWidget("expense"),
      kpiWidget("remaining"),
      kpiWidget("net_worth"),
      catalogWidget("cashflow_monthly", 12, "L"),
      catalogWidget("remaining_monthly", 6),
      catalogWidget("expense_mix", 6),
      catalogWidget("balance_by_account", 6),
      catalogWidget("savings_books", 6),
      catalogWidget("fund_balances", 12),
    ],
  },
  {
    key: "cashflow",
    name: "Dòng tiền",
    description: "Tiền vào, tiền ra, tích lũy và còn lại theo nhiều góc nhìn.",
    widgets: () => [
      kpiWidget("income"),
      kpiWidget("expense"),
      kpiWidget("allocation"),
      kpiWidget("allocation_rate"),
      catalogWidget("cashflow_monthly", 12, "L"),
      catalogWidget("remaining_monthly", 6),
      catalogWidget("allocation_rate", 6),
      catalogWidget("expense_mix", 6),
      catalogWidget("expense_by_owner", 6),
      catalogWidget("cashflow_ytd", 8),
      catalogWidget("waterfall_month", 4),
      catalogWidget("expense_heatmap", 6),
    ],
  },
  {
    key: "savings_funds",
    name: "Tiết kiệm & quỹ",
    description: "Sổ tiết kiệm, lịch đáo hạn, lãi dự kiến, số dư và mục tiêu quỹ.",
    widgets: () => [
      kpiWidget("savings_total"),
      kpiWidget("savings_due_soon_count"),
      kpiWidget("fund_total"),
      kpiWidget("fund_negative_count"),
      catalogWidget("savings_books", 6),
      catalogWidget("maturity_timeline", 6, "L"),
      catalogWidget("savings_trend", 6),
      catalogWidget("savings_allocation", 6),
      catalogWidget("expected_interest", 6),
      catalogWidget("fund_balances", 6),
      catalogWidget("fund_targets", 6),
      catalogWidget("fund_trend", 6),
      catalogWidget("fund_spending", 12),
    ],
  },
  {
    key: "loans",
    name: "Khoản vay",
    description: "Dư nợ, tiến độ trả, lịch trả sắp tới và lãi đã trả.",
    widgets: () => [
      kpiWidget("debt_remaining"),
      kpiWidget("net_worth"),
      catalogWidget("debt_by_liability", 6),
      catalogWidget("repayment_upcoming", 6),
      catalogWidget("debt_trend", 6),
      catalogWidget("interest_paid", 6),
      catalogWidget("net_worth_trend", 12),
    ],
  },
];

/** Mẫu dashboard theo khóa. */
export function templateOf(key) {
  return TEMPLATES.find((t) => t.key === key) || null;
}

/** Trang mới (trống hoặc từ mẫu). */
export function newPage(name, templateKey = null) {
  const t = templateKey ? templateOf(templateKey) : null;
  return { id: newId("p").toLowerCase().replace(/[^a-z0-9_]/g, "_").slice(0, 40), name, widgets: t ? t.widgets() : [] };
}

/**
 * Cấu hình mặc định (FR-033): một trang "Tổng quan" gồm 4 thẻ số (tiền vào, tiền ra, còn lại, tài sản ròng
 * tháng này) và biểu đồ 1, 2, 4, 12, 17, 22.
 */
export function buildDefaultConfig() {
  return {
    schemaVersion: 1,
    palette: "default",
    defaultPageId: "p_overview",
    pages: [{ id: "p_overview", name: "Tổng quan", widgets: templateOf("overview").widgets() }],
    customCharts: [],
  };
}
