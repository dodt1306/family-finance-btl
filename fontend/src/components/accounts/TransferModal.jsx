import { useEffect, useMemo, useState } from "react";
import Modal from "@/components/Modal";
import { accountApi, transactionApi } from "@/api/api";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { Field, FormActions, FormError, Money, MoneyInput } from "@/components/manage";
import { ACCOUNT_TYPE_LABEL } from "./accountTypes";

/**
 * Chuyển tiền giữa hai tài khoản (007 US2): ghi TRANSFER qua POST /api/transactions. Không đổi thu / chi.
 * Nguồn không phải tạm ứng không được âm: form hiện số tối đa, server từ chối (NEGATIVE_BALANCE).
 */
export default function TransferModal({ defaultFrom, onClose, onSaved }) {
  const { user } = useAuth();
  const toast = useToast();
  const [accounts, setAccounts] = useState([]);
  const [from, setFrom] = useState(defaultFrom || "");
  const [to, setTo] = useState("");
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(todayIso());
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  // Tạo một lần khi mở form, giữ nguyên khi bấm lưu lại (chống ghi trùng).
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  useEffect(() => {
    accountApi.list(user?.familyId).then((a) => setAccounts(Array.isArray(a) ? a : [])).catch((e) => setError(describeApiError(e)));
  }, [user?.familyId]);

  const source = useMemo(() => accounts.find((a) => a.id === from), [accounts, from]);
  const max = source && source.type !== "ADVANCE" ? Math.max(0, source.balance) : null;

  const submit = async (e) => {
    e.preventDefault();
    if (!from || !to) { setError("Chọn tài khoản nguồn và đích."); return; }
    if (from === to) { setError("Tài khoản nguồn và đích phải khác nhau."); return; }
    if (!amount || amount <= 0) { setError("Số tiền phải lớn hơn 0."); return; }
    if (max != null && amount > max) { setError(`Số dư nguồn không đủ: tối đa ${new Intl.NumberFormat("vi-VN").format(max)} đ.`); return; }
    setBusy(true);
    setError(null);
    try {
      // closingMonth bắt buộc: sp_save_transaction không tự suy từ ngày (MONTH_INVALID nếu thiếu).
      await transactionApi.save({ type: "TRANSFER", date, closingMonth: date.slice(0, 7), amount: Number(amount),
        // source bắt buộc (cột NOT NULL; sp_save_transaction không tự điền).
        accountFrom: from, accountTo: to, note: note || "Chuyển tiền", ownerType: "FAMILY", source: "MANUAL", requestId });
      toast.success("Đã chuyển tiền");
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  const option = (a) => <option key={a.id} value={a.id}>{a.name} · {ACCOUNT_TYPE_LABEL[a.type] || a.type}</option>;

  return (
    <Modal open title="Chuyển tiền giữa tài khoản" subtitle="Không làm thay đổi tổng thu / chi của tháng." onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Từ tài khoản" required hint={source ? <>Số dư: <Money value={source.balance} /></> : undefined}>
            <select className="select" value={from} onChange={(e) => setFrom(e.target.value)}>
              <option value="">— Chọn —</option>
              {accounts.map(option)}
            </select>
          </Field>
          <Field label="Đến tài khoản" required>
            <select className="select" value={to} onChange={(e) => setTo(e.target.value)}>
              <option value="">— Chọn —</option>
              {accounts.filter((a) => a.id !== from).map(option)}
            </select>
          </Field>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Số tiền" required hint={max != null ? <>Tối đa có thể chuyển: <Money value={max} /></> : undefined}>
            <MoneyInput value={amount} onChange={setAmount} />
          </Field>
          <Field label="Ngày">
            <input type="date" className="input" value={date} onChange={(e) => setDate(e.target.value)} />
          </Field>
        </div>
        <Field label="Ghi chú">
          <input className="input" value={note} onChange={(e) => setNote(e.target.value)} placeholder="Chuyển tiền" />
        </Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel="Chuyển tiền" />
      </form>
    </Modal>
  );
}
