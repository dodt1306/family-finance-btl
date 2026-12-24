import { useMemo, useState } from "react";
import { loanApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { formatVND } from "@/utils/money";
import { defaultInstallmentPrincipal, digits, grouped, installmentCount } from "@/utils/loan";

/**
 * Khai báo khoản vay có lịch (spec 004 US1):
 * - mode "create": tạo khoản vay mới (khoản nợ + điều khoản);
 * - mode "attach": bổ sung điều khoản cho khoản nợ có sẵn (FR-004). Dư nợ khai báo khác dư nợ hệ thống
 *   thì phải xác nhận điều chỉnh kèm lý do.
 */
export default function LoanFormModal({ mode = "create", liability, onClose, onSaved }) {
  const attach = mode === "attach";
  const [f, setF] = useState({
    name: "",
    creditorType: "BANK",
    contractNo: "",
    lender: "",
    loanAmount: "",
    annualRate: "",
    loanDate: "",
    maturityDate: "",
    paymentDay: "",
    installmentPrincipal: "",
    inProgress: attach,
    currentBalance: attach && liability?.remainingAmount ? String(liability.remainingAmount) : "",
    lastPaidDueDate: "",
  });
  const [confirm, setConfirm] = useState(null); // { systemBalance, bankBalance, difference }
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const set = (k) => (e) => setF((s) => ({ ...s, [k]: e.target.type === "checkbox" ? e.target.checked : e.target.value }));
  const setMoney = (k) => (e) => setF((s) => ({ ...s, [k]: digits(e.target.value) }));

  const count = installmentCount(f.loanDate, f.maturityDate);
  const autoPrincipal = defaultInstallmentPrincipal(Number(f.loanAmount), count);

  const payload = useMemo(() => {
    const p = {
      contractNo: f.contractNo.trim(),
      lender: f.lender.trim() || null,
      loanAmount: Number(f.loanAmount),
      annualRate: f.annualRate === "" ? null : Number(String(f.annualRate).replace(",", ".")),
      loanDate: f.loanDate,
      maturityDate: f.maturityDate,
      paymentDay: Number(f.paymentDay),
      installmentPrincipal: f.installmentPrincipal ? Number(f.installmentPrincipal) : null,
      currentBalance: f.inProgress && f.currentBalance ? Number(f.currentBalance) : null,
      lastPaidDueDate: f.inProgress && f.lastPaidDueDate ? f.lastPaidDueDate : null,
    };
    if (!attach) {
      p.name = f.name.trim() || `Vay ${f.contractNo.trim()}`;
      p.creditorType = f.creditorType;
    }
    return p;
  }, [f, attach]);

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      const detail = attach
        ? await loanApi.attachTerms(liability.id, {
            ...payload,
            ...(confirm && { confirmAdjustment: true, reason: reason.trim() }),
          })
        : await loanApi.create(payload);
      onSaved?.(detail);
      onClose();
    } catch (err) {
      if (err.code === "ADJUSTMENT_CONFIRM_REQUIRED" && err.data) {
        setConfirm(err.data);
        if (confirm) setError(describeApiError(err));
      } else {
        setError(describeApiError(err));
      }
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
      <form onSubmit={submit} className="bg-white w-full sm:max-w-2xl max-h-[92vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="bg-gradient-to-r from-indigo-600 to-purple-600 text-white px-5 py-4 flex items-center justify-between">
          <div className="min-w-0">
            <h2 className="text-lg font-bold">{attach ? "Bổ sung thông tin khoản vay" : "Thêm khoản vay"}</h2>
            {attach && <p className="text-xs text-white/80 truncate">{liability?.name}</p>}
          </div>
          <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1">✕</button>
        </div>

        <div className="p-5 space-y-4 overflow-y-auto">
          {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            {!attach && (
              <label className={field}>
                Tên khoản vay
                <input value={f.name} onChange={set("name")} placeholder="Vay mua nhà" className="input mt-1" />
              </label>
            )}
            {!attach && (
              <label className={field}>
                Loại chủ nợ
                <select value={f.creditorType} onChange={set("creditorType")} className="select mt-1">
                  <option value="BANK">Ngân hàng</option>
                  <option value="PARENTS">Bố mẹ</option>
                  <option value="PERSON">Cá nhân</option>
                </select>
              </label>
            )}
            <label className={field}>
              Số hợp đồng *
              <input required value={f.contractNo} onChange={set("contractNo")} placeholder="LD2617555608" className="input mt-1" />
            </label>
            <label className={field}>
              Đơn vị cho vay
              <input value={f.lender} onChange={set("lender")} placeholder="CN DONG DA" className="input mt-1" />
            </label>
            <label className={field}>
              Số tiền vay (VND) *
              <input required inputMode="numeric" value={grouped(f.loanAmount)} onChange={setMoney("loanAmount")} className="input mt-1" />
            </label>
            <label className={field}>
              Lãi suất (%/năm) *
              <input required inputMode="decimal" value={f.annualRate} onChange={set("annualRate")} placeholder="4,16" className="input mt-1" />
            </label>
            <label className={field}>
              Ngày vay *
              <input required type="date" value={f.loanDate} onChange={set("loanDate")} className="input mt-1" />
            </label>
            <label className={field}>
              Ngày đến hạn cuối *
              <input required type="date" value={f.maturityDate} onChange={set("maturityDate")} className="input mt-1" />
            </label>
            <label className={field}>
              Ngày trả hằng tháng (1–31) *
              <input required type="number" min="1" max="31" value={f.paymentDay} onChange={set("paymentDay")} className="input mt-1" />
            </label>
            <label className={field}>
              Gốc mỗi kỳ (để trống = tự tính)
              <input
                inputMode="numeric"
                value={grouped(f.installmentPrincipal)}
                onChange={setMoney("installmentPrincipal")}
                placeholder={autoPrincipal ? grouped(autoPrincipal) : ""}
                className="input mt-1"
              />
            </label>
          </div>

          {count > 0 && (
            <p className="text-xs text-slate-500">
              {count} kỳ · gốc mỗi kỳ {formatVND(Number(f.installmentPrincipal) || autoPrincipal)} ₫ (làm tròn lên hàng nghìn),
              kỳ cuối trả hết phần còn lại. Lãi tính theo ngày thực tế / 365 trên dư nợ giảm dần.
            </p>
          )}

          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input type="checkbox" checked={f.inProgress} onChange={set("inProgress")} />
            Khoản vay đang trả dở
          </label>

          {f.inProgress && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 rounded-lg bg-slate-50 p-3">
              <label className={field}>
                Dư nợ hiện tại (theo ngân hàng)
                <input inputMode="numeric" value={grouped(f.currentBalance)} onChange={setMoney("currentBalance")} className="input mt-1" />
              </label>
              <label className={field}>
                Kỳ đã trả gần nhất (ngày đến hạn)
                <input type="date" value={f.lastPaidDueDate} onChange={set("lastPaidDueDate")} className="input mt-1" />
              </label>
              <p className="sm:col-span-2 text-[11px] text-slate-500">
                Lịch trả tính tiếp từ dư nợ này; các kỳ trước đó không tạo giao dịch.
              </p>
            </div>
          )}

          {confirm && (
            <div className="rounded-lg border border-amber-300 bg-amber-50 p-3 space-y-2">
              <p className="text-sm text-amber-900">
                Dư nợ khai báo <b>{formatVND(confirm.bankBalance)}</b> khác dư nợ hệ thống{" "}
                <b>{formatVND(confirm.systemBalance)}</b> ({confirm.difference > 0 ? "+" : "−"}
                {formatVND(Math.abs(confirm.difference))}). Lưu sẽ ghi một điều chỉnh dư nợ.
              </p>
              <input
                required
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                placeholder="Lý do điều chỉnh (bắt buộc)"
                className="input"
              />
            </div>
          )}
        </div>

        <div className="flex flex-col-reverse sm:flex-row sm:justify-end gap-3 px-5 py-4 border-t">
          <button type="button" onClick={onClose} className="btn w-full sm:w-auto border border-slate-300 hover:bg-gray-50">Hủy</button>
          <button type="submit" disabled={saving || (confirm && !reason.trim())} className="btn btn-primary w-full sm:w-auto disabled:opacity-50">
            {saving ? "Đang lưu…" : confirm ? "Xác nhận điều chỉnh & lưu" : "Lưu"}
          </button>
        </div>
      </form>
    </div>
  );
}
