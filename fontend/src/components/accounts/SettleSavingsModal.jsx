import { useEffect, useState } from "react";
import Modal from "@/components/Modal";
import { accountApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { Field, FormActions, FormError, Money, MoneyInput } from "@/components/manage";

/**
 * Tất toán sổ (007 FR-019a): ghi thu tiền lãi vào sổ, chuyển toàn bộ số dư sang tài khoản nhận, đóng sổ,
 * trong một lần lưu.
 */
export default function SettleSavingsModal({ account, onClose, onSaved }) {
  const { user } = useAuth();
  const toast = useToast();
  const [accounts, setAccounts] = useState([]);
  const [interest, setInterest] = useState(account.savings?.expectedInterest ?? 0);
  const [target, setTarget] = useState("");
  const [date, setDate] = useState(todayIso());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  useEffect(() => {
    accountApi.list(user?.familyId).then((a) => {
      const list = (Array.isArray(a) ? a : []).filter((x) => x.id !== account.id);
      setAccounts(list);
      setTarget((t) => t || list.find((x) => x.type === "CASH")?.id || list[0]?.id || "");
    }).catch((e) => setError(describeApiError(e)));
  }, [user?.familyId, account.id]);

  const total = Number(account.balance || 0) + Number(interest || 0);
  const targetName = accounts.find((a) => a.id === target)?.name;

  const submit = async (e) => {
    e.preventDefault();
    if (!target) { setError("Chọn tài khoản nhận."); return; }
    setBusy(true);
    setError(null);
    try {
      await accountApi.settle(account.id, { interest: interest === "" ? 0 : Number(interest), targetAccountId: target, date, requestId });
      toast.success(`Đã tất toán sổ "${account.name}"`);
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Tất toán sổ tiết kiệm" subtitle={account.name} onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <div className="rounded-xl bg-slate-100 px-3 py-2 text-sm">Số dư sổ: <b><Money value={account.balance} /></b></div>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Tiền lãi thực nhận" hint="Mặc định = lãi dự kiến; có thể sửa hoặc để 0.">
            <MoneyInput value={interest} onChange={setInterest} />
          </Field>
          <Field label="Ngày tất toán">
            <input type="date" className="input" value={date} onChange={(e) => setDate(e.target.value)} />
          </Field>
        </div>
        <Field label="Tài khoản nhận" required>
          <select className="select" value={target} onChange={(e) => setTarget(e.target.value)}>
            <option value="">— Chọn —</option>
            {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
          </select>
        </Field>
        <div className="rounded-xl border border-indigo-100 bg-indigo-50 px-3 py-2 text-sm text-indigo-900">
          Sẽ ghi thu lãi <b><Money value={interest || 0} /></b>, chuyển <b><Money value={total} /></b>
          {targetName ? <> về <b>{targetName}</b></> : null} và đóng sổ.
        </div>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel="Tất toán" />
      </form>
    </Modal>
  );
}
