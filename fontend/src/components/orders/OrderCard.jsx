import React from "react";
import { ChevronDown, ImageOff, Store } from "lucide-react";
import { ORDER_STATUS } from "@/utils/orderStatus";
import { formatDate, formatDay, money } from "@/utils/orderFormat";
import OrderSelectBox from "./OrderSelectBox";
import OrderStatusBadge from "./OrderStatusBadge";

/**
 * Thẻ một đơn. Đầu đơn làm mới (spec 006 US3); khối sản phẩm giữ NGUYÊN markup cũ (FR-013).
 * Đơn đã khóa được làm mờ nhẹ, vẫn xem / mở rộng sản phẩm được (FR-008a).
 */
export default function OrderCard({
  order,
  status,
  selectedLiabilityId,
  saving,
  expanded,
  onToggleExpanded,
  onToggleSelect,
}) {
  const orderKey = String(order?.id ?? order?.orderId ?? "");
  const items = Array.isArray(order?.items) ? order.items : [];
  const shopName = order?.seller || "Chưa xác định";
  const locked = status === ORDER_STATUS.LOCKED;
  const checked = status === ORDER_STATUS.ATTACHED_SELECTED;

  const ring = locked ? "border-emerald-200" : "border-slate-200";

  return (
    <div className={`overflow-hidden rounded-2xl border bg-white shadow-sm transition ${ring} ${locked ? "opacity-75" : ""}`}>
      {/* Đầu đơn */}
      <div
        // Đơn đã khóa: bấm vào đầu đơn cũng báo lý do (US1 kịch bản 2); ô tích tự xử lý cú bấm của nó.
        onClick={locked ? (e) => { if (!e.target.closest("button")) onToggleSelect(order); } : undefined}
        className={`flex items-start gap-3 border-b px-3 py-2.5 sm:px-4 ${
          locked ? "cursor-not-allowed border-emerald-100 bg-emerald-50/50" : "border-slate-100 bg-slate-50/70"
        }`}
      >
        <div className="pt-0.5">
          <OrderSelectBox
            status={status}
            checked={checked}
            disabled={saving}
            lockedMonth={order?.lockedMonth}
            onToggle={() => onToggleSelect(order)}
          />
        </div>

        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <span className="inline-flex min-w-0 items-center gap-1.5 text-sm font-semibold text-slate-900">
              <Store className="h-3.5 w-3.5 shrink-0 text-slate-400" />
              <span className="truncate">{shopName}</span>
            </span>
            <OrderStatusBadge status={status} order={order} selectedLiabilityId={selectedLiabilityId} />
          </div>
          <div className="mt-0.5 flex flex-wrap items-center gap-x-1.5 text-xs text-slate-500">
            <span className="font-medium text-slate-700">Đơn #{order?.id}</span>
            <span aria-hidden="true">·</span>
            <span title="Ngày đặt">Đặt {formatDate(order?.orderDate)}</span>
            {order?.deliveredDate && (
              <>
                <span aria-hidden="true" className="hidden sm:inline">·</span>
                <span className="hidden sm:inline" title="Ngày giao">Giao {formatDay(order.deliveredDate)}</span>
              </>
            )}
          </div>
        </div>

        <div className="shrink-0 text-right">
          <div className="text-sm font-bold text-orange-600 sm:text-base">{money(order?.totalPayment || 0)}</div>
          {!locked && order?.settledAmount > 0 && (
            <div className="text-[11px] text-emerald-600" title="Phần đã được trả bằng tiền của tháng đã chốt">
              Đã trả {money(order.settledAmount)}
            </div>
          )}
        </div>
      </div>

      {/* Items in Order — giữ nguyên giao diện cũ (spec 006 FR-013) */}
      <div className="divide-y divide-slate-100">
        {items.slice(0, expanded ? items.length : 1).map((item, idx) => (
          <div key={`${orderKey}-${idx}`} className="p-2.5 sm:p-3 flex gap-2.5 sm:gap-3 hover:bg-slate-50 transition">
            {/* Product Image */}
            <div className="h-20 w-20 sm:h-24 sm:w-24 shrink-0 overflow-hidden rounded-lg border border-slate-200 bg-slate-100">
              {item?.imageUrl ? (
                <img
                  src={item.imageUrl}
                  alt={item?.productName || "product"}
                  className="h-full w-full object-cover"
                  loading="lazy"
                />
              ) : (
                <div className="flex h-full w-full items-center justify-center">
                  <ImageOff className="h-5 w-5 text-slate-400" />
                </div>
              )}
            </div>

            {/* Product Details */}
            <div className="min-w-0 flex-1">
              <h4 className="text-sm font-medium text-slate-900 line-clamp-2 mb-1">
                {item?.productName || "Không có tên"}
              </h4>
              <span className="text-xs text-slate-500">
                SL: <span className="font-medium text-slate-700">{item?.quantity ?? 0}</span>
              </span>
            </div>
          </div>
        ))}
        {items.length > 1 && (
          <button
            onClick={() => onToggleExpanded(orderKey)}
            className="w-full px-3 py-2 text-xs sm:text-sm font-medium text-slate-600 hover:bg-slate-50 transition flex items-center justify-center gap-2"
          >
            {expanded ? (
              <>
                <ChevronDown className="h-4 w-4 rotate-180" />
                Ẩn {items.length - 1} sản phẩm khác
              </>
            ) : (
              <>
                <ChevronDown className="h-4 w-4" />
                Xem {items.length - 1} sản phẩm khác
              </>
            )}
          </button>
        )}
      </div>
    </div>
  );
}
