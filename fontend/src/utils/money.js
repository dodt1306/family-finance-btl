/** Số tiền có dấu phân cách hàng nghìn. */
export const formatVND = v => new Intl.NumberFormat('vi-VN').format(v)

/* ===== 008: định dạng cho biểu đồ (tooltip luôn đầy đủ; trục / nhãn có thể rút gọn) ===== */

const MASK = "•••";

/** "12.500.000 ₫"; null/undefined → "—". */
export function formatFull(v, { hide = false } = {}) {
  if (v === null || v === undefined || Number.isNaN(v)) return "—";
  if (hide) return MASK;
  return `${formatVND(Math.round(v))} ₫`;
}

/** Rút gọn kiểu Việt Nam: "350 tr", "1,2 tỷ", "850 N"; giữ dấu âm. */
export function formatShort(v, { hide = false } = {}) {
  if (v === null || v === undefined || Number.isNaN(v)) return "—";
  if (hide) return MASK;
  const sign = v < 0 ? "-" : "";
  const a = Math.abs(v);
  const fmt = (n) => new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 }).format(n);
  if (a >= 1e9) return `${sign}${fmt(a / 1e9)} tỷ`;
  if (a >= 1e6) return `${sign}${fmt(a / 1e6)} tr`;
  if (a >= 1e3) return `${sign}${fmt(a / 1e3)} N`;
  return `${sign}${fmt(a)}`;
}

/** "12,5%"; null → "—". */
export function formatPercent(v, { hide = false, digits = 1 } = {}) {
  if (v === null || v === undefined || Number.isNaN(v)) return "—";
  if (hide) return MASK;
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: digits }).format(v)}%`;
}

/** Giá trị theo đơn vị của chỉ số: VND | PERCENT | COUNT. */
export function formatValue(v, unit = "VND", { short = false, hide = false } = {}) {
  if (unit === "PERCENT") return formatPercent(v, { hide });
  if (unit === "COUNT") return v === null || v === undefined ? "—" : hide ? MASK : formatVND(v);
  return short ? formatShort(v, { hide }) : formatFull(v, { hide });
}

/** Ký hiệu thay cho số tiền đang ẩn. */
export const maskAmount = () => MASK;
