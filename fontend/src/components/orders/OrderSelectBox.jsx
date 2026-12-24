import React from "react";
import { Check, Lock } from "lucide-react";
import { ORDER_STATUS } from "@/utils/orderStatus";
import { formatMonth } from "@/utils/orderFormat";

/**
 * Ô tích của đơn — vùng bấm 40×40px (FR-017). Đơn đã khóa: ô xanh có ổ khóa, aria-disabled,
 * bấm chỉ để trang báo lý do (FR-008).
 */
export default function OrderSelectBox({ status, checked, disabled, lockedMonth, onToggle }) {
  const locked = status === ORDER_STATUS.LOCKED;
  const title = locked
    ? `Đã thanh toán trong tháng ${formatMonth(lockedMonth)} đã chốt — không thể bỏ tích`
    : checked
      ? "Bỏ tích để gỡ đơn khỏi khoản nợ"
      : "Tích để gắn đơn vào khoản nợ đang chọn";

  let box;
  if (locked) {
    box = "border-emerald-500 bg-emerald-500 text-white";
  } else if (checked) {
    box = "border-orange-500 bg-orange-500 text-white group-hover:bg-orange-600";
  } else {
    box = "border-slate-300 bg-white text-transparent group-hover:border-orange-400";
  }

  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={locked || checked}
      aria-disabled={locked || disabled ? "true" : undefined}
      title={title}
      onClick={() => !disabled && onToggle?.()}
      className={`group -m-2 flex h-10 w-10 shrink-0 items-center justify-center rounded-lg focus:outline-none focus-visible:ring-2 focus-visible:ring-orange-400 ${
        locked ? "cursor-not-allowed" : disabled ? "cursor-wait" : "cursor-pointer"
      }`}
    >
      <span className={`flex h-5 w-5 items-center justify-center rounded-md border-2 transition ${box}`}>
        {locked ? <Lock className="h-3 w-3" strokeWidth={3} /> : <Check className="h-3.5 w-3.5" strokeWidth={3} />}
      </span>
    </button>
  );
}
