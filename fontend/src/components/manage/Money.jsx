// Số tiền VND thống nhất (007 FR-006): dấu chấm phân cách hàng nghìn, hậu tố "đ", số âm màu cảnh báo.
const fmt = new Intl.NumberFormat("vi-VN");

/** Số tiền kiểu Việt Nam, tùy chọn kèm dấu cộng. */
export function formatMoney(value, { signed = false } = {}) {
  const n = Number(value || 0);
  const sign = signed && n > 0 ? "+" : "";
  return `${sign}${fmt.format(n)} đ`;
}

/** Hiển thị số tiền, số âm đổi màu. */
export default function Money({ value, signed = false, className = "", negativeClass = "text-rose-600" }) {
  const n = Number(value || 0);
  return (
    <span className={`tabular-nums whitespace-nowrap ${n < 0 ? negativeClass : ""} ${className}`}>
      {formatMoney(n, { signed })}
    </span>
  );
}
