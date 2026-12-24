import { formatVND } from "@/utils/money";

/**
 * Mua trả sau phát sinh trong tháng (đơn đang gắn khoản nợ). Chỉ để xem: KHÔNG tính vào chi
 * hay tiền có thể chi — chi tiêu được tính khi trả nợ (quyết định của feature 002).
 */
export default function CreditPurchaseSection({ amount = 0, count = 0 }) {
  if (!amount) return null;
  return (
    <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 flex items-center justify-between gap-3">
      <div className="min-w-0">
        <div className="text-sm font-semibold text-amber-800">🛒 Mua trả sau phát sinh trong tháng</div>
        <div className="text-xs text-amber-700">
          {count} đơn đang gắn khoản nợ · chưa tính vào chi, sẽ tính khi trả nợ
        </div>
      </div>
      <span className="text-base font-bold text-amber-800 whitespace-nowrap">{formatVND(amount)}</span>
    </div>
  );
}
