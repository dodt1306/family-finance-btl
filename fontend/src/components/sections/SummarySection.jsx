import { formatVND } from "@/utils/money";

/** Khối số tổng hợp của tháng. */
export default function SummarySection({ summary }) {
  return (
    <section className="px-6 py-5 border-b border-[#eee]">
      <h2 className="mb-3 text-[16px] font-semibold">
        💵 PHÂN BỔ & CHI TIÊU (Tổng quan)
      </h2>

      <div className="grid grid-cols-3 gap-3">
        {[
          ["💸 EXPENSE", summary.expense],
          // Trước đây đọc summary.transfer (gồm cả chuyển khoản nội bộ); nay là tổng phân bổ vào quỹ/tiết kiệm.
          ["🏦 PHÂN BỔ", summary.allocation ?? summary.transfer],
          ["💵 CÒN LẠI", summary.spendable],
        ].map(([label, value]) => (
          <div
            key={label}
            className="border border-[#eee] rounded-[10px] p-3 text-center"
          >
            <div className="text-[13px] text-[#666]">{label}</div>
            <div className="text-[18px] font-bold mt-1">
              {formatVND(value)}
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}
