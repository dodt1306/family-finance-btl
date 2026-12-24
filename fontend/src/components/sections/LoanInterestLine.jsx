import { formatVND } from "@/utils/money";

/**
 * "Trong đó lãi vay" (spec 004 FR-010a): phần lãi của các khoản trả nợ vay có tháng hạch toán là
 * tháng này. Đã nằm trong tổng chi — chỉ tách ra để xem, không cộng thêm.
 */
export default function LoanInterestLine({ amount = 0 }) {
  if (!amount) return null;
  return (
    <div className="rounded-xl border border-orange-200 bg-orange-50 px-4 py-3 flex items-center justify-between gap-3">
      <div className="min-w-0">
        <div className="text-sm font-semibold text-orange-800">🏦 Trong đó lãi vay</div>
        <div className="text-xs text-orange-700">Phần lãi của các khoản trả nợ vay tháng này · đã tính trong tổng chi</div>
      </div>
      <span className="text-base font-bold text-orange-800 whitespace-nowrap">{formatVND(amount)}</span>
    </div>
  );
}
