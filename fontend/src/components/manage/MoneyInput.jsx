import { useEffect, useState } from "react";

const fmt = new Intl.NumberFormat("vi-VN");

/**
 * Ô nhập tiền: hiển thị có dấu chấm phân cách, trả về số nguyên (hoặc "" khi rỗng).
 * allowNegative: cho phép dấu "-" (số dư ban đầu của tài khoản tạm ứng).
 */
export default function MoneyInput({ value, onChange, allowNegative = false, placeholder = "0", className = "", ...rest }) {
  const toText = (v) => (v === "" || v == null || Number.isNaN(Number(v)) ? "" : fmt.format(Number(v)));
  const [text, setText] = useState(toText(value));

  useEffect(() => {
    const current = text.replace(/[^\d-]/g, "");
    if (String(value ?? "") !== current && !(value === "" && (current === "" || current === "-"))) {
      setText(toText(value));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value]);

  const handle = (e) => {
    const raw = e.target.value;
    const neg = allowNegative && raw.trim().startsWith("-");
    const digits = raw.replace(/\D/g, "");
    if (!digits) {
      setText(neg ? "-" : "");
      onChange("");
      return;
    }
    const n = Number(digits) * (neg ? -1 : 1);
    setText(fmt.format(n));
    onChange(n);
  };

  return (
    <div className="relative">
      <input
        {...rest}
        inputMode="numeric"
        className={`input pr-8 text-right tabular-nums ${className}`}
        value={text}
        placeholder={placeholder}
        onChange={handle}
      />
      <span className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-sm text-slate-400">đ</span>
    </div>
  );
}
