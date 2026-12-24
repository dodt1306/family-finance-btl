import { useEffect, useState } from "react";
import { monthClosingApi } from "@/api/api";
import { formatVND } from "@/utils/money";
import { describeApiError } from "@/utils/apiErrors";

const GROUP_LABEL = { SPENDABLE: "Dùng được", RESERVE: "Tích lũy", ADVANCE: "Ứng trước" };

/** Tháng liền trước. */
function prevMonthOf(month) {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(y, m - 2, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

/** Lý do chưa chốt được tháng. */
function blockingText(data) {
  if (!data?.blockingReason) return null;
  if (data.blockingReason === "PREV_MONTH_NOT_CLOSED") {
    const latest = data.latestClosedMonth ? `tháng chốt gần nhất: ${data.latestClosedMonth}` : "chưa chốt tháng nào";
    return `Phải chốt tháng ${prevMonthOf(data.month)} trước (${latest}). Các tháng được chốt lần lượt, kể cả tháng không có giao dịch.`;
  }
  if (data.blockingReason === "MONTH_ALREADY_CLOSED") {
    return data.closingId ? "Tháng này đã được chốt." : `Tháng này đã khóa vì sớm hơn tháng chốt gần nhất (${data.latestClosedMonth}).`;
  }
  return data.blockingReason;
}

/**
 * Chốt số dư tháng (US3): xem trước số dư từng tài khoản và tổng tháng, chốt có xác nhận,
 * mở lại tháng chốt gần nhất với lý do bắt buộc, xem lịch sử các bản chốt đã thay thế.
 */
export default function MonthClosingPanel({ month, periodStatus, onChanged, embedded = false }) {
  // embedded: hiển thị trong thanh biểu tượng của Home (đã có tiêu đề riêng) -> luôn mở, ẩn tiêu đề.
  const [expanded, setExpanded] = useState(embedded);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [confirming, setConfirming] = useState(false);
  const [reopenReason, setReopenReason] = useState("");
  const isClosed = periodStatus === "CLOSED";

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      if (isClosed) {
        try {
          setData(await monthClosingApi.get(month));
          return;
        } catch (e) {
          if (e.code !== "CLOSING_NOT_FOUND") throw e;
        }
      }
      setData(await monthClosingApi.preview(month));
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    setData(null);
    setConfirming(false);
    setReopenReason("");
    setError(null);
    if (expanded) load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [month, periodStatus, expanded]);

  const handleClose = async () => {
    setBusy(true);
    setError(null);
    try {
      setData(await monthClosingApi.close(month));
      setConfirming(false);
      await onChanged?.();
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setBusy(false);
    }
  };

  const handleReopen = async () => {
    if (!reopenReason.trim()) {
      setError("Vui lòng nhập lý do mở lại tháng.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await monthClosingApi.reopen(month, reopenReason.trim());
      setReopenReason("");
      await onChanged?.();
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setBusy(false);
    }
  };

  const totals = data && [
    ["Chuyển từ tháng trước", data.carryIn],
    ["Thu", data.totalIncome],
    ["Chi", data.totalExpense],
    ["Phân bổ", data.totalAllocation],
    ["Rút quỹ", data.totalWithdrawal],
    ["Điều chỉnh kỳ trước", data.adjustmentNet],
  ];

  return (
    <div className={embedded ? "" : "bg-white rounded-xl border border-slate-200 overflow-hidden"}>
      {!embedded && <button
        type="button"
        onClick={() => setExpanded((v) => !v)}
        className="w-full section-header flex items-center justify-between text-left"
      >
        <span className="font-bold text-slate-800 flex items-center gap-2 text-sm sm:text-base">
          🔒 Chốt số dư tháng
          <span className={`text-xs font-medium px-2 py-0.5 rounded-full ${isClosed ? "bg-slate-800 text-white" : "bg-emerald-100 text-emerald-700"}`}>
            {isClosed ? "Đã chốt" : "Đang mở"}
          </span>
        </span>
        <span className="text-slate-400 text-xs">{expanded ? "▲ Thu gọn" : "▼ Xem"}</span>
      </button>}

      {expanded && (
        <div className="p-3 sm:p-4 space-y-4">
          {loading && <p className="text-sm text-slate-500">Đang tải…</p>}
          {error && <p role="alert" className="text-sm text-rose-600">{error}</p>}

          {data && (
            <>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                {totals.map(([label, value]) => (
                  <div key={label} className="rounded-lg bg-slate-50 px-3 py-2">
                    <div className="text-[11px] text-slate-500">{label}</div>
                    <div className="text-sm font-semibold text-slate-800">{formatVND(value ?? 0)}</div>
                  </div>
                ))}
                <div className={`rounded-lg px-3 py-2 ${data.result < 0 ? "bg-rose-50" : "bg-emerald-50"}`}>
                  <div className="text-[11px] text-slate-500">{data.result < 0 ? "Kết quả (thiếu)" : "Kết quả (dư)"}</div>
                  <div className={`text-sm font-bold ${data.result < 0 ? "text-rose-700" : "text-emerald-700"}`}>{formatVND(data.result ?? 0)}</div>
                </div>
              </div>

              <div className="overflow-x-auto">
                <table className="w-full text-xs sm:text-sm">
                  <thead>
                    <tr className="text-left text-slate-500 border-b">
                      <th className="py-1.5 pr-2 font-medium">Tài khoản</th>
                      <th className="py-1.5 px-2 font-medium text-right">Đầu kỳ</th>
                      <th className="py-1.5 px-2 font-medium text-right">Tăng</th>
                      <th className="py-1.5 px-2 font-medium text-right">Giảm</th>
                      <th className="py-1.5 pl-2 font-medium text-right">Cuối kỳ</th>
                    </tr>
                  </thead>
                  <tbody>
                    {(data.accounts || []).map((a) => (
                      <tr key={a.accountId} className="border-b border-slate-100">
                        <td className="py-1.5 pr-2">
                          <div className="text-slate-700">{a.accountName}</div>
                          <div className="text-[11px] text-slate-400">{GROUP_LABEL[a.group] || a.group}</div>
                        </td>
                        <td className="py-1.5 px-2 text-right">{formatVND(a.openingBalance)}</td>
                        <td className="py-1.5 px-2 text-right text-emerald-600">+{formatVND(a.totalIncrease)}</td>
                        <td className="py-1.5 px-2 text-right text-rose-600">−{formatVND(a.totalDecrease)}</td>
                        <td className={`py-1.5 pl-2 text-right font-semibold ${a.closingBalance < 0 ? "text-rose-700" : "text-slate-800"}`}>
                          {formatVND(a.closingBalance)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {!isClosed && data.canClose && !confirming && (
                <button type="button" onClick={() => setConfirming(true)} className="btn bg-slate-800 text-white hover:bg-slate-900">
                  Chốt tháng {month}
                </button>
              )}
              {!isClosed && data.canClose && confirming && (
                <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 space-y-2">
                  <p className="text-sm text-amber-800">
                    Sau khi chốt, mọi giao dịch của tháng {month} chỉ sửa được bằng điều chỉnh ghi vào tháng đang mở.
                    Kết quả {formatVND(data.result ?? 0)} sẽ được chuyển sang tháng sau.
                  </p>
                  <div className="flex gap-2">
                    <button type="button" disabled={busy} onClick={handleClose} className="btn bg-slate-800 text-white hover:bg-slate-900 disabled:opacity-50">
                      {busy ? "Đang chốt…" : "Xác nhận chốt"}
                    </button>
                    <button type="button" onClick={() => setConfirming(false)} className="btn border border-slate-300 hover:bg-slate-50">Huỷ</button>
                  </div>
                </div>
              )}
              {!data.canClose && blockingText(data) && (
                <p className="text-sm text-slate-600">{blockingText(data)}</p>
              )}

              {data.closingId && (
                <div className="space-y-2 border-t pt-3">
                  <p className="text-xs text-slate-500">
                    Chốt lúc {data.closedAt ? new Date(data.closedAt).toLocaleString("vi-VN") : "—"} · chuyển sang tháng sau {formatVND(data.carryOver ?? 0)}
                  </p>
                  <div className="flex flex-col sm:flex-row gap-2">
                    <input
                      type="text"
                      value={reopenReason}
                      onChange={(e) => setReopenReason(e.target.value)}
                      placeholder="Lý do mở lại (bắt buộc)"
                      className="input flex-1"
                    />
                    <button type="button" disabled={busy} onClick={handleReopen} className="btn border border-rose-300 text-rose-700 hover:bg-rose-50 disabled:opacity-50">
                      Mở lại tháng
                    </button>
                  </div>
                  <p className="text-[11px] text-slate-400">Chỉ mở lại được tháng chốt gần nhất. Bản chốt hiện tại được giữ lại trong lịch sử.</p>

                  {data.history?.length > 0 && (
                    <div>
                      <div className="text-xs font-medium text-slate-500 mb-1">Các bản chốt trước (đã thay thế)</div>
                      <ul className="space-y-1">
                        {data.history.map((h) => (
                          <li key={h.closingId} className="text-xs text-slate-600">
                            Kết quả {formatVND(h.result ?? 0)} · mở lại lúc {h.supersededAt ? new Date(h.supersededAt).toLocaleString("vi-VN") : "—"}
                            {h.supersededReason ? ` · Lý do: ${h.supersededReason}` : ""}
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                </div>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
}
