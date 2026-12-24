import { useMemo, useState } from "react";
import { describeApiError } from "@/utils/apiErrors";
import { digits, grouped } from "@/utils/loan";
import { KIND_LABEL } from "@/components/RecurringItemFormModal";

/** YYYY-MM sang mm/yyyy. */
const monthLabel = (m) => (m ? m.split("-").reverse().join("/") : "");
/** Ngày hôm nay dạng ISO. */
const todayIso = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
/** Mã yêu cầu duy nhất để không ghi trùng. */
const newRequestId = () =>
  (typeof crypto !== "undefined" && crypto.randomUUID
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`);

/**
 * Sửa rồi đồng ý một gợi ý cố định (spec 005 FR-013, FR-014, FR-014a):
 * - điền sẵn số tiền, ngày gợi ý, tài khoản / quỹ / khoản nợ, ghi chú;
 * - tháng của gợi ý đã khóa → ghi vào tháng hiện tại, ngày mặc định hôm nay;
 * - requestId sinh một lần khi mở để bấm lại không ghi trùng.
 */
export default function SuggestionAcceptModal({ suggestion, currentMonth, accounts = [], funds = [], onClose, onAccept }) {
  const s = suggestion;
  const redirect = s.periodClosed && currentMonth && currentMonth !== s.month;
  const [requestId] = useState(newRequestId);
  const [f, setF] = useState({
    amount: String(s.amount),
    date: redirect ? todayIso() : s.suggestedDate,
    accountFrom: s.accountFrom || "",
    accountTo: s.accountTo || "",
    fundId: s.fundId || "",
    note: s.note || s.name,
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const set = (k) => (e) => setF((x) => ({ ...x, [k]: e.target.value }));

  const targetMonth = redirect ? currentMonth : s.month;
  const showFrom = s.kind !== "INCOME" && !(s.kind === "DEBT" && s.fundId);
  const showTo = s.kind === "INCOME";
  const showFund = s.kind === "FUND" || (s.kind === "DEBT" && s.fundId);
  const cashAccounts = useMemo(() => accounts.filter((a) => a.type !== "FUND"), [accounts]);

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      await onAccept({
        requestId,
        amount: Number(f.amount),
        date: f.date,
        note: f.note.trim() || null,
        targetMonth,
        ...(showFrom && f.accountFrom && { accountFrom: f.accountFrom }),
        ...(showTo && f.accountTo && { accountTo: f.accountTo }),
        ...(showFund && f.fundId && { fundId: f.fundId }),
      });
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  const field = "block text-xs text-slate-600";
  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <form onSubmit={submit} className="bg-white w-full sm:max-w-lg max-h-[92vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="bg-gradient-to-r from-amber-500 to-orange-500 text-white px-5 py-4 flex items-center justify-between">
          <div className="min-w-0">
            <h2 className="text-lg font-bold truncate">{s.name}</h2>
            <p className="text-xs text-white/85">{KIND_LABEL[s.kind]} · gợi ý tháng {monthLabel(s.month)}</p>
          </div>
          <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1" aria-label="Đóng">✕</button>
        </div>

        <div className="p-5 space-y-3 overflow-y-auto">
          {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
          {redirect && (
            <div className="rounded-lg border border-amber-300 bg-amber-50 px-3 py-2 text-sm text-amber-900">
              🔒 Tháng {monthLabel(s.month)} đã khóa — giao dịch sẽ ghi vào tháng <b>{monthLabel(currentMonth)}</b>.
            </div>
          )}
          {s.needsTarget && (
            <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
              Tài khoản / quỹ / khoản nợ của mục này không còn dùng được: hãy chọn lại.
            </div>
          )}

          <label className={field}>
            Số tiền (VND) *
            <input required inputMode="numeric" value={grouped(f.amount)}
              onChange={(e) => setF((x) => ({ ...x, amount: digits(e.target.value) }))} className="input mt-1" />
          </label>
          <label className={field}>
            Ngày *
            <input required type="date" value={f.date} onChange={set("date")} className="input mt-1" />
          </label>
          {showTo && (
            <label className={field}>
              Tài khoản nhận *
              <select required value={f.accountTo} onChange={set("accountTo")} className="select mt-1">
                <option value="">— Chọn tài khoản —</option>
                {cashAccounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
              </select>
            </label>
          )}
          {showFrom && (
            <label className={field}>
              Tài khoản chi *
              <select required value={f.accountFrom} onChange={set("accountFrom")} className="select mt-1">
                <option value="">— Chọn tài khoản —</option>
                {cashAccounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
              </select>
            </label>
          )}
          {showFund && (
            <label className={field}>
              Quỹ *
              <select required value={f.fundId} onChange={set("fundId")} className="select mt-1">
                <option value="">— Chọn quỹ —</option>
                {funds.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
              </select>
            </label>
          )}
          <label className={field}>
            Ghi chú
            <input maxLength={500} value={f.note} onChange={set("note")} className="input mt-1" />
          </label>
          <p className="text-[11px] text-slate-500">Sửa ở đây chỉ áp dụng cho lần này; cấu hình của mục không đổi.</p>
        </div>

        <div className="border-t border-slate-200 px-5 py-3 flex justify-end gap-2">
          <button type="button" onClick={onClose} className="px-4 py-2 rounded-lg text-slate-600 hover:bg-slate-100">Hủy</button>
          <button type="submit" disabled={saving || !Number(f.amount)}
            className="px-4 py-2 rounded-lg bg-amber-500 text-white font-semibold hover:bg-amber-600 disabled:opacity-50">
            {saving ? "Đang ghi…" : `Đồng ý · ghi vào ${monthLabel(targetMonth)}`}
          </button>
        </div>
      </form>
    </div>
  );
}
