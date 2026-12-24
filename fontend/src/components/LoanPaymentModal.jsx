import { useEffect, useMemo, useRef, useState } from "react";
import { loanApi } from "@/api/api";
import { describeApiError, notifyFundWarnings } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { formatVND } from "@/utils/money";
import { digits, fmtDate, grouped, statusLabel, todayIso } from "@/utils/loan";

/**
 * Trả một kỳ nợ vay với số gợi ý (spec 004 US2, FR-009): gốc / lãi / tổng điền sẵn, người dùng
 * chỉ cần chọn tài khoản rồi xác nhận (SC-002). Gốc trừ dư nợ, lãi tính vào chi.
 */
export default function LoanPaymentModal({ loan, accounts = [], onClose, onPaid }) {
  const toast = useToast();
  const [date, setDate] = useState(todayIso());
  const [suggestion, setSuggestion] = useState(null);
  const [principal, setPrincipal] = useState("");
  const [interest, setInterest] = useState("");
  const [accountFrom, setAccountFrom] = useState("");
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const requestId = useRef(crypto?.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`);

  useEffect(() => {
    if (!accountFrom && accounts.length) setAccountFrom(accounts[0].id);
  }, [accounts, accountFrom]);

  useEffect(() => {
    if (!loan?.liabilityId || !date) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    loanApi
      .suggestion(loan.liabilityId, date)
      .then((s) => {
        if (cancelled) return;
        setSuggestion(s);
        setPrincipal(String(s?.principal ?? 0));
        setInterest(String(s?.interest ?? 0));
      })
      .catch((e) => { if (!cancelled) setError(describeApiError(e)); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [loan?.liabilityId, date]);

  const total = (Number(principal) || 0) + (Number(interest) || 0);
  const badge = useMemo(() => statusLabel(suggestion), [suggestion]);

  if (!loan) return null;

  const submit = async (e) => {
    e.preventDefault();
    if (!suggestion?.installmentNo || total <= 0 || !accountFrom) return;
    setSaving(true);
    setError(null);
    try {
      const res = await loanApi.pay(loan.liabilityId, {
        requestId: requestId.current,
        installmentNo: suggestion.installmentNo,
        principal: Number(principal) || 0,
        interest: Number(interest) || 0,
        accountFrom,
        date,
        closingMonth: suggestion.closingMonth,
        ownerType: "FAMILY",
      });
      notifyFundWarnings(res, toast);
      onPaid?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <form
        onSubmit={submit}
        className="bg-white w-full sm:max-w-md max-h-[90vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden"
      >
        <div className="bg-gradient-to-r from-indigo-600 to-purple-600 text-white px-5 py-4 flex items-center justify-between">
          <div className="min-w-0">
            <h2 className="text-lg font-bold">Trả nợ vay</h2>
            <p className="text-xs text-white/80 truncate">{loan.name}{loan.contractNo ? ` · ${loan.contractNo}` : ""}</p>
          </div>
          <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1">✕</button>
        </div>

        <div className="p-5 space-y-4 overflow-y-auto">
          {error && (
            <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>
          )}

          <label className="block text-xs text-slate-600">
            Ngày trả
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input mt-1" />
          </label>

          {loading && <p className="text-sm text-slate-500">Đang tính số phải trả…</p>}

          {!loading && suggestion && !suggestion.installmentNo && (
            <p className="text-sm text-emerald-700">Khoản vay đã trả hết lịch.</p>
          )}

          {!loading && suggestion?.installmentNo && (
            <div className="rounded-xl border border-indigo-200 bg-indigo-50/60 p-4 space-y-3">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <div className="text-sm font-semibold text-indigo-900">
                  Kỳ {suggestion.installmentNo} · hạn {fmtDate(suggestion.dueDate)}
                </div>
                {badge && <span className={`text-[11px] font-medium px-2 py-0.5 rounded-full ${badge.cls}`}>{badge.text}</span>}
              </div>
              {suggestion.currentMonthAlreadyPaid && (
                <div className="text-xs text-amber-800 bg-amber-50 border border-amber-200 rounded px-2 py-1">
                  Kỳ của tháng này đã trả — số dưới đây là kỳ tiếp theo.
                </div>
              )}
              {suggestion.partial && (
                <div className="text-xs text-amber-800">Kỳ này đã trả một phần: số gợi ý là phần còn thiếu.</div>
              )}
              <div className="grid grid-cols-2 gap-3">
                <label className="text-xs text-slate-600">
                  Gốc
                  <input inputMode="numeric" value={grouped(principal)} onChange={(e) => setPrincipal(digits(e.target.value))} className="input mt-1" />
                </label>
                <label className="text-xs text-slate-600">
                  Lãi
                  <input inputMode="numeric" value={grouped(interest)} onChange={(e) => setInterest(digits(e.target.value))} className="input mt-1" />
                </label>
              </div>
              <div className="flex items-center justify-between border-t border-indigo-200 pt-2">
                <span className="text-sm text-slate-600">Tổng phải trả</span>
                <span className="text-lg font-bold text-indigo-900">{formatVND(total)} ₫</span>
              </div>
              <p className="text-[11px] text-slate-500">
                Ghi thành 2 giao dịch: gốc (trừ dư nợ) và lãi (tính vào chi tháng {suggestion.closingMonth}).
              </p>
            </div>
          )}

          <label className="block text-xs text-slate-600">
            Trả từ tài khoản
            <select value={accountFrom} onChange={(e) => setAccountFrom(e.target.value)} className="select mt-1">
              {accounts.map((a) => (
                <option key={a.id} value={a.id}>{a.name}</option>
              ))}
            </select>
          </label>
        </div>

        <div className="flex flex-col-reverse sm:flex-row sm:justify-end gap-3 px-5 py-4 border-t">
          <button type="button" onClick={onClose} className="btn w-full sm:w-auto border border-slate-300 hover:bg-gray-50">Hủy</button>
          <button
            type="submit"
            disabled={saving || loading || !suggestion?.installmentNo || total <= 0 || !accountFrom}
            className="btn btn-primary w-full sm:w-auto disabled:opacity-50"
          >
            {saving ? "Đang ghi…" : "Xác nhận trả"}
          </button>
        </div>
      </form>
    </div>
  );
}
