import { useEffect, useState } from "react";
import { liabilityApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";

const MOVEMENT_LABEL = {
  INITIAL_PRINCIPAL: { text: "Số gốc ban đầu", cls: "bg-slate-100 text-slate-700" },
  ORDER_ATTACH: { text: "Gắn đơn", cls: "bg-amber-100 text-amber-700" },
  ORDER_DETACH: { text: "Gỡ đơn", cls: "bg-sky-100 text-sky-700" },
  MIGRATION_ADJUST: { text: "Điều chỉnh chuyển đổi", cls: "bg-violet-100 text-violet-700" },
  MANUAL_ADJUST: { text: "Điều chỉnh dư nợ", cls: "bg-violet-100 text-violet-700" },
};

// 004: thành phần của khoản trả nợ vay có lịch, và đổi điều khoản.
const COMPONENT_LABEL = { PRINCIPAL: "gốc", INTEREST: "lãi", PREPAYMENT: "trả trước" };
const TERM_LABEL = { RATE: "Đổi lãi suất", INSTALLMENT_PRINCIPAL: "Đổi gốc mỗi kỳ" };
const TERM_ORIGIN = { INITIAL: "khai báo", USER: null, PREPAYMENT: "do trả trước" };

const PAYMENT_LABEL = {
  ORIGINAL: "Trả nợ",
  REPLACEMENT: "Trả nợ (đã sửa)",
  REVERSAL: "Hủy / sửa khoản trả",
  ADJUSTMENT: "Điều chỉnh kỳ trước",
};

const ORIGIN_LABEL = { AUTO_EMAIL: "tự động từ email", MIGRATION: "chuyển đổi", MANUAL: null };

/**
 * Lịch sử khoản nợ (spec 003 FR-010): biến động số gốc (gắn / gỡ đơn, ...) và các khoản trả nợ.
 * Số tiền có dấu theo ảnh hưởng lên số còn lại: + làm nợ tăng, − làm nợ giảm.
 */
export default function LiabilityHistoryModal({ liability, onClose }) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    if (!liability?.id) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    setData(null);
    liabilityApi
      .history(liability.id)
      .then((d) => { if (!cancelled) setData(d); })
      .catch((e) => { if (!cancelled) setError(describeApiError(e)); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [liability?.id]);

  if (!liability) return null;

  const items = Array.isArray(data?.items) ? [...data.items].reverse() : [];

  return (
    <div
      className="fixed inset-0 bg-black/40 flex items-end sm:items-center justify-center z-[60] p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="bg-white w-full sm:max-w-xl max-h-[85vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="px-4 sm:px-5 py-3 border-b flex items-center justify-between">
          <div>
            <h3 className="font-bold text-slate-800">Lịch sử khoản nợ</h3>
            <p className="text-xs text-slate-500 truncate">{liability.name || liability.id}</p>
          </div>
          <button type="button" onClick={onClose} className="text-xl text-slate-500 hover:text-slate-800 p-1">✕</button>
        </div>

        {data && (
          <div className="grid grid-cols-3 gap-2 px-4 sm:px-5 py-3 border-b bg-slate-50 text-center">
            <div>
              <div className="text-[11px] text-slate-500">Số gốc</div>
              <div className="text-sm font-semibold">{formatVND(data.principal)}</div>
            </div>
            <div>
              <div className="text-[11px] text-slate-500">Đã trả</div>
              <div className="text-sm font-semibold">{formatVND(data.paid)}</div>
            </div>
            <div>
              <div className="text-[11px] text-slate-500">Còn lại</div>
              <div className={`text-sm font-semibold ${data.status === "PAID_OFF" ? "text-emerald-700" : "text-rose-700"}`}>
                {formatVND(data.remaining)}{data.status === "PAID_OFF" ? " · Đã trả xong" : ""}
              </div>
            </div>
          </div>
        )}

        <div className="p-4 sm:p-5 overflow-y-auto space-y-2">
          {loading && <p className="text-sm text-slate-500">Đang tải…</p>}
          {error && <p role="alert" className="text-sm text-rose-600">{error}</p>}
          {!loading && !error && data && items.length === 0 && (
            <p className="text-sm text-slate-500">Chưa có biến động nào.</p>
          )}

          {items.map((it, idx) => {
            if (it.source === "TERM_CHANGE") {
              const isRate = it.kind === "RATE";
              const origin = TERM_ORIGIN[it.origin];
              return (
                <div key={`T-${it.createdAt}-${idx}`} className="flex items-start gap-3 py-1.5 border-b border-slate-100 last:border-0">
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-indigo-100 text-indigo-700">
                        {TERM_LABEL[it.kind] || it.kind}
                      </span>
                      <span className="text-[11px] text-slate-500">
                        từ {it.effectiveDate}{origin ? ` · ${origin}` : ""}
                      </span>
                    </div>
                    {it.note && <p className="text-xs text-slate-600 mt-0.5 truncate">{it.note}</p>}
                    <p className="text-[11px] text-slate-400 mt-0.5">
                      {it.createdAt ? new Date(it.createdAt).toLocaleString("vi-VN") : ""}
                      {" · "}
                      {it.createdByName || (it.createdBy ? "Người dùng khác" : "Hệ thống")}
                    </p>
                  </div>
                  <span className="text-sm font-semibold whitespace-nowrap text-indigo-700">
                    {isRate ? `${Number(it.termValue)}%/năm` : formatVND(it.termValue)}
                  </span>
                </div>
              );
            }
            if (it.component === "INTEREST") {
              const v = it.interestAmount ?? 0;
              return (
                <div key={`I-${it.createdAt}-${idx}`} className="flex items-start gap-3 py-1.5 border-b border-slate-100 last:border-0">
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="text-[11px] font-medium px-2 py-0.5 rounded-full bg-orange-100 text-orange-700">
                        {v >= 0 ? "Trả lãi" : "Hủy / sửa phần lãi"}
                      </span>
                      <span className="text-[11px] text-slate-500">
                        kỳ {it.installmentNo} · tháng {it.closingMonth} · không trừ dư nợ
                      </span>
                    </div>
                    <p className="text-[11px] text-slate-400 mt-0.5">
                      {it.createdAt ? new Date(it.createdAt).toLocaleString("vi-VN") : ""}
                    </p>
                  </div>
                  <span className="text-sm font-semibold whitespace-nowrap text-orange-600">
                    {v >= 0 ? "" : "−"}{formatVND(Math.abs(v))} lãi
                  </span>
                </div>
              );
            }
            const movement = it.source === "MOVEMENT";
            const label = movement
              ? MOVEMENT_LABEL[it.kind] || { text: it.kind, cls: "bg-slate-100 text-slate-700" }
              : { text: PAYMENT_LABEL[it.kind] || it.kind, cls: it.amount > 0 ? "bg-rose-100 text-rose-700" : "bg-emerald-100 text-emerald-700" };
            const origin = movement ? ORIGIN_LABEL[it.origin] : null;
            return (
              <div key={`${it.source}-${it.createdAt}-${idx}`} className="flex items-start gap-3 py-1.5 border-b border-slate-100 last:border-0">
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className={`text-[11px] font-medium px-2 py-0.5 rounded-full ${label.cls}`}>{label.text}</span>
                    <span className="text-[11px] text-slate-500">
                      {movement ? `tháng ${it.effectiveMonth}` : `tháng ${it.closingMonth}`}
                      {it.orderId ? ` · đơn #${it.orderId}` : ""}
                      {it.component ? ` · ${COMPONENT_LABEL[it.component] || it.component}` : ""}
                      {it.installmentNo ? ` kỳ ${it.installmentNo}` : ""}
                      {origin ? ` · ${origin}` : ""}
                    </span>
                  </div>
                  {it.note && <p className="text-xs text-slate-600 mt-0.5 truncate">{it.note}</p>}
                  <p className="text-[11px] text-slate-400 mt-0.5">
                    {it.createdAt ? new Date(it.createdAt).toLocaleString("vi-VN") : ""}
                    {" · "}
                    {it.createdByName || (it.createdBy ? "Người dùng khác" : "Hệ thống")}
                  </p>
                </div>
                <span className={`text-sm font-semibold whitespace-nowrap ${it.amount > 0 ? "text-rose-600" : "text-emerald-600"}`}>
                  {it.amount > 0 ? "+" : "−"}{formatVND(Math.abs(it.amount))}
                </span>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}
