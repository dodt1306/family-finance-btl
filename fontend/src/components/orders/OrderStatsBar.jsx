import React from "react";
import { money } from "@/utils/orderFormat";

/**
 * Thống kê (FR-011): số đơn, chi tiêu, sản phẩm theo danh sách lọc; đã chọn; đã thanh toán.
 * Một dải chữ gọn, không khung, để dành chỗ cho danh sách đơn.
 */
export default function OrderStatsBar({ stats }) {
  const items = [
    { label: "Số đơn", value: stats.totalOrders },
    { label: "Chi tiêu", value: money(stats.totalSpend) },
    { label: "Sản phẩm", value: stats.totalItems },
    { label: "Đã chọn", value: money(stats.totalSelectedPrice), tone: "text-orange-600" },
    { label: "Đã thanh toán", value: `${stats.lockedCount} đơn`, tone: "text-emerald-600" },
  ];
  return (
    // Dính ngay dưới đầu trang (cao 65px) khi cuộn; nền đặc tràn hết chiều ngang để không chồng lên thẻ đơn.
    <section className="sticky top-[65px] z-10 -mx-4 flex flex-wrap items-baseline gap-x-5 gap-y-1 border-y border-slate-200 bg-slate-100/95 px-4 py-2 backdrop-blur sm:-mx-6 sm:px-6">
      {items.map(({ label, value, tone }) => (
        <div key={label} className="flex items-baseline gap-1.5">
          <span className="text-xs text-slate-500">{label}</span>
          <span className={`text-sm font-semibold ${tone || "text-slate-900"}`}>{value}</span>
        </div>
      ))}
    </section>
  );
}
