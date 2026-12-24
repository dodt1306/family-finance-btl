import { useEffect, useMemo, useState } from "react";
import { recurringApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { formatVND } from "@/utils/money";
import { digits, grouped } from "@/utils/loan";

export const KIND_LABEL = {
  INCOME: "Thu nhập",
  EXPENSE: "Chi tiêu",
  FUND: "Trích quỹ",
  DEBT: "Trả nợ",
};

/** YYYY-MM sang mm/yyyy. */
const monthLabel = (m) => (m ? m.split("-").reverse().join("/") : "");
/** Tháng hiện tại dạng YYYY-MM. */
const currentMonth = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

/**
 * Tạo / sửa mục thu chi cố định (spec 005 US1): loại, tài khoản / quỹ / khoản nợ, số tiền cố định hoặc
 * theo chu kỳ (2–12 tháng), ngày gợi ý, xem trước 6 tháng tới.
 */
export default function RecurringItemFormModal({ item, accounts, funds, liabilities, onClose, onSaved }) {
  const editing = !!item;
  const [f, setF] = useState(() => ({
    name: item?.name || "",
    kind: item?.kind || "INCOME",
    debtSource: item?.debtSource || "ACCOUNT",
    ownerType: item?.ownerType || "FAMILY",
    accountFrom: item?.accountFrom || "",
    accountTo: item?.accountTo || "",
    fundId: item?.fundId || "",
    liabilityId: item?.liabilityId || "",
    patternType: item?.patternType || "FIXED",
    fixedAmount: item?.fixedAmount ? String(item.fixedAmount) : "",
    startMonth: item?.startMonth || currentMonth(),
    cycleAmounts: item?.cycleAmounts?.length ? item.cycleAmounts.map(String) : ["", ""],
    suggestionDay: item?.suggestionDay ? String(item.suggestionDay) : "1",
    note: item?.note || "",
  }));
  const [preview, setPreview] = useState([]);
  const [previewError, setPreviewError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const set = (k) => (e) => setF((s) => ({ ...s, [k]: e.target.value }));
  const cyclic = f.patternType === "CYCLIC";

  // Khoản vay có lịch (004) đã có gợi ý riêng: không cho chọn (FR-025). Ẩn khoản nợ đã trả xong.
  const debtOptions = useMemo(
    () => liabilities.filter((l) => !l.hasLoanTerms && (l.status !== "PAID_OFF" || l.id === f.liabilityId)),
    [liabilities, f.liabilityId]
  );

  const setCycle = (i, v) => setF((s) => {
    const next = [...s.cycleAmounts];
    next[i] = digits(v);
    return { ...s, cycleAmounts: next };
  });
  const addRow = () => setF((s) => (s.cycleAmounts.length >= 12 ? s : { ...s, cycleAmounts: [...s.cycleAmounts, ""] }));
  const removeRow = (i) => setF((s) => (s.cycleAmounts.length <= 2 ? s : {
    ...s, cycleAmounts: s.cycleAmounts.filter((_, j) => j !== i),
  }));
  const moveRow = (i, d) => setF((s) => {
    const j = i + d;
    if (j < 0 || j >= s.cycleAmounts.length) return s;
    const next = [...s.cycleAmounts];
    [next[i], next[j]] = [next[j], next[i]];
    return { ...s, cycleAmounts: next };
  });

  const amountPart = useMemo(() => ({
    patternType: f.patternType,
    fixedAmount: cyclic ? null : (f.fixedAmount ? Number(f.fixedAmount) : null),
    startMonth: cyclic ? f.startMonth : null,
    cycleAmounts: cyclic ? f.cycleAmounts.map((a) => (a === "" ? null : Number(a))) : [],
  }), [f.patternType, f.fixedAmount, f.startMonth, f.cycleAmounts, cyclic]);

  // Xem trước 6 tháng tới (FR-007), chờ người dùng ngừng gõ.
  useEffect(() => {
    const ready = cyclic
      ? amountPart.cycleAmounts.length >= 2 && amountPart.cycleAmounts.every((a) => a > 0) && amountPart.startMonth
      : amountPart.fixedAmount > 0;
    if (!ready) {
      setPreview([]);
      setPreviewError(null);
      return undefined;
    }
    const t = setTimeout(async () => {
      try {
        setPreview(await recurringApi.preview({ ...amountPart, months: 6 }));
        setPreviewError(null);
      } catch (e) {
        setPreview([]);
        setPreviewError(describeApiError(e));
      }
    }, 300);
    return () => clearTimeout(t);
  }, [amountPart, cyclic]);

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    const payload = {
      name: f.name.trim(),
      kind: f.kind,
      debtSource: f.kind === "DEBT" ? f.debtSource : null,
      ownerType: f.ownerType,
      accountFrom: f.accountFrom || null,
      accountTo: f.accountTo || null,
      fundId: f.fundId || null,
      liabilityId: f.liabilityId || null,
      ...amountPart,
      suggestionDay: Number(f.suggestionDay),
      note: f.note.trim() || null,
      ...(editing && { version: item.version }),
    };
    try {
      const saved = editing ? await recurringApi.update(item.id, payload) : await recurringApi.create(payload);
      onSaved?.(saved);
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  const field = "block text-xs text-slate-600";
  const accountSelect = (key, label) => (
    <label className={field}>
      {label} *
      <select required value={f[key]} onChange={set(key)} className="select mt-1">
        <option value="">— Chọn tài khoản —</option>
        {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
      </select>
    </label>
  );
  // 007 FR-035: quỹ đang khóa không nhận khoản chi (trả nợ từ quỹ); nạp vào quỹ khóa vẫn được.
  const fundSelect = (forExpense) => (
    <label className={field}>
      Quỹ *
      <select required value={f.fundId} onChange={set("fundId")} className="select mt-1">
        <option value="">— Chọn quỹ —</option>
        {funds.filter((x) => !forExpense || !x.locked || x.id === f.fundId)
          .map((x) => <option key={x.id} value={x.id}>{x.name}{x.locked ? " (đang khóa)" : ""}</option>)}
      </select>
    </label>
  );

  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <form onSubmit={submit} className="bg-white w-full sm:max-w-2xl max-h-[92vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="bg-gradient-to-r from-amber-500 to-orange-500 text-white px-5 py-4 flex items-center justify-between">
          <h2 className="text-lg font-bold">{editing ? "Sửa mục cố định" : "Thêm mục cố định"}</h2>
          <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1" aria-label="Đóng">✕</button>
        </div>

        <div className="p-5 space-y-4 overflow-y-auto">
          {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

          <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Loại mục">
            {Object.entries(KIND_LABEL).map(([k, label]) => (
              <button
                key={k}
                type="button"
                role="radio"
                aria-checked={f.kind === k}
                onClick={() => setF((s) => ({ ...s, kind: k }))}
                className={`px-3 py-1.5 rounded-full text-sm border ${f.kind === k
                  ? "bg-amber-500 border-amber-500 text-white"
                  : "bg-white border-slate-300 text-slate-700 hover:bg-slate-50"}`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label className={field}>
              Tên mục *
              <input required maxLength={100} value={f.name} onChange={set("name")} placeholder="Lương, tiền nhà, học phí…" className="input mt-1" />
            </label>

            {f.kind === "INCOME" && accountSelect("accountTo", "Tài khoản nhận")}
            {f.kind === "EXPENSE" && accountSelect("accountFrom", "Tài khoản chi")}
            {f.kind === "FUND" && (
              <>
                {accountSelect("accountFrom", "Tài khoản chi")}
                {fundSelect(false)}
              </>
            )}
            {f.kind === "DEBT" && (
              <>
                <label className={field}>
                  Khoản nợ *
                  <select required value={f.liabilityId} onChange={set("liabilityId")} className="select mt-1">
                    <option value="">— Chọn khoản nợ —</option>
                    {debtOptions.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
                  </select>
                  <span className="block mt-1 text-[11px] text-slate-400">Khoản vay ngân hàng có lịch trả dùng gợi ý ở màn hình Quản lý nợ.</span>
                </label>
                <label className={field}>
                  Trả từ
                  <select value={f.debtSource} onChange={set("debtSource")} className="select mt-1">
                    <option value="ACCOUNT">Tài khoản</option>
                    <option value="FUND">Quỹ</option>
                  </select>
                </label>
                {f.debtSource === "FUND" ? fundSelect(true) : accountSelect("accountFrom", "Tài khoản chi")}
              </>
            )}

            <label className={field}>
              Ngày gợi ý hằng tháng (1–31) *
              <input required type="number" min="1" max="31" value={f.suggestionDay} onChange={set("suggestionDay")} className="input mt-1" />
              <span className="block mt-1 text-[11px] text-slate-400">
                Gợi ý hiện từ mồng {f.suggestionDay || "?"}; tháng ngắn hơn thì vào ngày cuối tháng.
              </span>
            </label>
            <label className={field}>
              Ghi chú
              <input maxLength={500} value={f.note} onChange={set("note")} className="input mt-1" />
            </label>
          </div>

          <fieldset className="rounded-xl border border-slate-200 p-3 space-y-3">
            <legend className="px-1 text-sm font-semibold text-slate-700">Số tiền</legend>
            <div className="flex gap-4 text-sm">
              {[["FIXED", "Cố định"], ["CYCLIC", "Theo chu kỳ"]].map(([v, label]) => (
                <label key={v} className="flex items-center gap-1.5">
                  <input type="radio" name="patternType" value={v} checked={f.patternType === v} onChange={set("patternType")} />
                  {label}
                </label>
              ))}
            </div>

            {!cyclic && (
              <label className={field}>
                Số tiền mỗi tháng (VND) *
                <input required inputMode="numeric" value={grouped(f.fixedAmount)}
                  onChange={(e) => setF((s) => ({ ...s, fixedAmount: digits(e.target.value) }))} className="input mt-1" />
              </label>
            )}

            {cyclic && (
              <div className="space-y-2">
                <label className={field}>
                  Tháng bắt đầu chu kỳ (ứng với dòng 1) *
                  <input required type="month" value={f.startMonth} onChange={set("startMonth")} className="input mt-1 sm:max-w-xs" />
                </label>
                <ol className="space-y-2">
                  {f.cycleAmounts.map((a, i) => {
                    const bad = a !== "" && Number(a) <= 0;
                    return (
                      <li key={i} className="flex items-center gap-2">
                        <span className="w-28 shrink-0 text-xs text-slate-500">
                          Dòng {i + 1}{f.startMonth && <> · {monthLabel(addMonths(f.startMonth, i))}</>}
                        </span>
                        <input
                          required
                          inputMode="numeric"
                          aria-label={`Số tiền dòng ${i + 1}`}
                          aria-invalid={bad}
                          value={grouped(a)}
                          onChange={(e) => setCycle(i, e.target.value)}
                          className={`input flex-1 min-w-0 ${bad ? "border-rose-400" : ""}`}
                        />
                        <button type="button" onClick={() => moveRow(i, -1)} disabled={i === 0} className="px-1.5 text-slate-500 disabled:opacity-30" aria-label="Lên">↑</button>
                        <button type="button" onClick={() => moveRow(i, 1)} disabled={i === f.cycleAmounts.length - 1} className="px-1.5 text-slate-500 disabled:opacity-30" aria-label="Xuống">↓</button>
                        <button type="button" onClick={() => removeRow(i)} disabled={f.cycleAmounts.length <= 2} className="px-1.5 text-rose-500 disabled:opacity-30" aria-label="Xóa dòng">✕</button>
                      </li>
                    );
                  })}
                </ol>
                <button type="button" onClick={addRow} disabled={f.cycleAmounts.length >= 12}
                  className="text-sm text-amber-700 font-medium disabled:opacity-40">
                  + Thêm tháng ({f.cycleAmounts.length}/12)
                </button>
                <p className="text-[11px] text-slate-500">
                  Hết {f.cycleAmounts.length} tháng thì quay lại dòng 1. Ví dụ lương 10: 40tr, 11: 42tr, 12: 38tr → bắt đầu 10, nhập 3 dòng.
                </p>
              </div>
            )}

            {previewError && <p className="text-xs text-rose-600">{previewError}</p>}
            {preview.length > 0 && (
              <div>
                <div className="text-xs font-medium text-slate-600 mb-1">6 tháng tới</div>
                <div className="grid grid-cols-2 sm:grid-cols-3 gap-1.5">
                  {preview.map((p) => (
                    <div key={p.month} className="rounded-lg bg-amber-50 px-2 py-1.5 text-xs">
                      <span className="text-slate-500">{monthLabel(p.month)}</span>{" "}
                      <b className="text-slate-800">{formatVND(p.amount)}</b>
                      {cyclic && <span className="text-slate-400"> · dòng {p.cycleIndex}</span>}
                    </div>
                  ))}
                </div>
              </div>
            )}
          </fieldset>
        </div>

        <div className="border-t border-slate-200 px-5 py-3 flex justify-end gap-2">
          <button type="button" onClick={onClose} className="px-4 py-2 rounded-lg text-slate-600 hover:bg-slate-100">Hủy</button>
          <button type="submit" disabled={saving} className="px-4 py-2 rounded-lg bg-amber-500 text-white font-semibold hover:bg-amber-600 disabled:opacity-50">
            {saving ? "Đang lưu…" : "Lưu"}
          </button>
        </div>
      </form>
    </div>
  );
}

/** Cộng n tháng vào tháng YYYY-MM. */
function addMonths(ym, n) {
  const [y, m] = ym.split("-").map(Number);
  const d = new Date(y, m - 1 + n, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}
