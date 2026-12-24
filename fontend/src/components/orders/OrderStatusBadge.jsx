import React from "react";
import { Circle, Link2, Lock, ArrowLeftRight } from "lucide-react";
import { ORDER_STATUS } from "@/utils/orderStatus";
import { formatMonth } from "@/utils/orderFormat";

/** Nhãn trạng thái đơn: có chữ + màu + biểu tượng, không chỉ dựa vào màu (FR-009). */
export default function OrderStatusBadge({ status, order, selectedLiabilityId }) {
  const base = "inline-flex max-w-full items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium ring-1 ring-inset";

  if (status === ORDER_STATUS.LOCKED) {
    const other = order?.liabilitiesId && String(order.liabilitiesId) !== String(selectedLiabilityId || "");
    return (
      <span className={`${base} bg-emerald-50 text-emerald-700 ring-emerald-200`}>
        <Lock className="h-3 w-3 shrink-0" />
        <span className="truncate">
          Đã thanh toán · {formatMonth(order?.lockedMonth)}
          {other && order?.liabilityName ? ` · ${order.liabilityName}` : ""}
        </span>
      </span>
    );
  }
  if (status === ORDER_STATUS.ATTACHED_SELECTED) {
    return (
      <span className={`${base} bg-orange-50 text-orange-700 ring-orange-200`}>
        <Link2 className="h-3 w-3 shrink-0" />
        <span className="truncate">Đã gắn {order?.liabilityName || "khoản nợ"}</span>
      </span>
    );
  }
  if (status === ORDER_STATUS.ATTACHED_OTHER) {
    return (
      <span className={`${base} bg-sky-50 text-sky-700 ring-sky-200`}>
        <ArrowLeftRight className="h-3 w-3 shrink-0" />
        <span className="truncate">Đang gắn {order?.liabilityName || "khoản nợ khác"}</span>
      </span>
    );
  }
  return (
    <span className={`${base} bg-slate-50 text-slate-600 ring-slate-200`}>
      <Circle className="h-2.5 w-2.5 shrink-0" />
      Chưa gắn
    </span>
  );
}
