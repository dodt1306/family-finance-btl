import { useEffect, useState } from "react";
import { monthApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";

/**
 * Giao dịch đã hủy của tháng (FR-005, SC-002): chỉ tải khi người dùng bật xem, không ảnh hưởng
 * các phần tính toán của trang. Bấm vào một dòng để xem lịch sử bút toán.
 */
export default function VoidedTransactionsSection({ month, familyId, onShowHistory }) {
  const [show, setShow] = useState(false);
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    setItems([]);
    setError(null);
    if (!show || !familyId) return;
    let cancelled = false;
    setLoading(true);
    monthApi
      .getDetail(month, familyId, { includeVoided: true })
      .then((d) => {
        if (cancelled) return;
        const list = Array.isArray(d?.transactions) ? d.transactions : [];
        setItems(list.filter((t) => t.status === "VOIDED"));
      })
      .catch((e) => { if (!cancelled) setError(describeApiError(e)); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [show, month, familyId]);

  return (
    <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
      <label className="section-header flex items-center gap-2 text-sm text-slate-700 cursor-pointer">
        <input type="checkbox" checked={show} onChange={(e) => setShow(e.target.checked)} />
        Hiện giao dịch đã hủy trong tháng
      </label>
      {show && (
        <div className="p-3 sm:p-4">
          {loading && <p className="text-sm text-slate-500">Đang tải…</p>}
          {error && <p role="alert" className="text-sm text-rose-600">{error}</p>}
          {!loading && !error && items.length === 0 && <p className="text-sm text-slate-500">Không có giao dịch nào bị hủy.</p>}
          <div className="space-y-1">
            {items.map((item) => (
              <button
                type="button"
                key={item.id}
                onClick={() => onShowHistory?.(item)}
                className="w-full flex items-center gap-2 py-1.5 px-1 rounded hover:bg-slate-50 text-left"
              >
                <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-rose-100 text-rose-700">Đã hủy</span>
                <span className="text-xs text-slate-400 hidden sm:inline">{item.date}</span>
                <span className="text-sm text-slate-500 line-through truncate flex-1">{item.name || "—"}</span>
                <span className="text-sm text-slate-500 line-through">{formatVND(item.amount)}</span>
                {item.voidedAt && (
                  <span className="text-[11px] text-slate-400 hidden sm:inline whitespace-nowrap">
                    {new Date(item.voidedAt).toLocaleString("vi-VN")}
                    {item.voidedBy ? ` · ${item.voidedBy}` : ""}
                  </span>
                )}
                <span className="text-xs text-indigo-600">🕘 Lịch sử</span>
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
