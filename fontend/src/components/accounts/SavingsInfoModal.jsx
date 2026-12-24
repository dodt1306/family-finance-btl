import { useMemo, useState } from "react";
import Modal from "@/components/Modal";
import { accountApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { fmtDate } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError } from "@/components/manage";

/** Cộng n tháng vào ngày ISO. */
const addMonths = (iso, n) => {
  if (!iso || !n) return null;
  const [y, m, d] = iso.split("-").map(Number);
  const target = new Date(y, m - 1 + Number(n), 1);
  const last = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate();
  target.setDate(Math.min(d, last));
  return target;
};

/** Thông tin sổ tiết kiệm (007 US5): số sổ, ngân hàng, ngày gửi, kỳ hạn, lãi suất. */
export default function SavingsInfoModal({ account, onClose, onSaved }) {
  const toast = useToast();
  const s = account.savings || {};
  const [depositNo, setDepositNo] = useState(s.depositNo || "");
  const [bank, setBank] = useState(s.bank || "");
  const [depositDate, setDepositDate] = useState(s.depositDate || "");
  const [termMonths, setTermMonths] = useState(s.termMonths ?? "");
  const [annualRate, setAnnualRate] = useState(s.annualRate ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const maturity = useMemo(() => addMonths(depositDate, termMonths), [depositDate, termMonths]);

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await accountApi.saveSavings(account.id, {
        depositNo, bank, depositDate: depositDate || null,
        termMonths: termMonths === "" ? null : Number(termMonths),
        annualRate: annualRate === "" ? null : Number(String(annualRate).replace(",", ".")),
        version: s.version ?? null,
      });
      toast.success("Đã lưu thông tin sổ");
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Thông tin sổ tiết kiệm" subtitle={account.name} onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Số sổ / số hợp đồng"><input className="input" value={depositNo} onChange={(e) => setDepositNo(e.target.value)} maxLength={60} /></Field>
          <Field label="Ngân hàng"><input className="input" value={bank} onChange={(e) => setBank(e.target.value)} maxLength={120} /></Field>
          <Field label="Ngày gửi"><input type="date" className="input" value={depositDate} onChange={(e) => setDepositDate(e.target.value)} /></Field>
          <Field label="Kỳ hạn (tháng)"><input type="number" min={1} max={120} className="input" value={termMonths} onChange={(e) => setTermMonths(e.target.value)} /></Field>
          <Field label="Lãi suất (%/năm)"><input inputMode="decimal" className="input" value={annualRate} onChange={(e) => setAnnualRate(e.target.value)} placeholder="5,0" /></Field>
          <Field label="Ngày đáo hạn (tự tính)">
            <div className="input bg-slate-100 text-slate-600">{maturity ? fmtDate(maturity) : "—"}</div>
          </Field>
        </div>
        <p className="text-xs text-slate-500">Lãi dự kiến chỉ để tham khảo, không tự ghi vào sổ. Tiền lãi vào sổ khi bạn ghi giao dịch thu lãi hoặc tất toán.</p>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} />
      </form>
    </Modal>
  );
}
