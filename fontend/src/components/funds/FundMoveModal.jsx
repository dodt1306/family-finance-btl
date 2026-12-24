import { useMemo, useState } from "react";
import Modal from "@/components/Modal";
import { fundApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError, Money, MoneyInput } from "@/components/manage";

const UNALLOCATED = "__unallocated__";

/**
 * Phân bổ / chuyển giữa quỹ / trả về chưa phân bổ (007 FR-034), trong cùng một tài khoản chứa.
 * Không đổi số dư tài khoản, không tính thu / chi.
 */
export default function FundMoveModal({ group, defaultFrom, defaultTo, onClose, onSaved }) {
  const toast = useToast();
  const funds = group.funds.filter((f) => !f.closed);
  const [from, setFrom] = useState(defaultFrom ?? UNALLOCATED);
  const [to, setTo] = useState(defaultTo ?? funds.find((f) => f.id !== defaultFrom)?.id ?? UNALLOCATED);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(todayIso());
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  const available = useMemo(() => (from === UNALLOCATED
    ? group.unallocated
    : funds.find((f) => f.id === from)?.balance ?? 0), [from, funds, group.unallocated]);

  const submit = async (e) => {
    e.preventDefault();
    if (from === to) { setError("Nguồn và đích phải khác nhau."); return; }
    if (!amount || amount <= 0) { setError("Số tiền phải lớn hơn 0."); return; }
    if (amount > available) { setError(`Nguồn không đủ: tối đa ${new Intl.NumberFormat("vi-VN").format(Math.max(0, available))} đ.`); return; }
    setBusy(true);
    setError(null);
    try {
      await fundApi.move({
        accountId: group.accountId, date, note, requestId,
        lines: [{ fromFundId: from === UNALLOCATED ? null : from, toFundId: to === UNALLOCATED ? null : to, amount }],
      });
      toast.success("Đã chuyển tiền giữa quỹ");
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  const options = (exclude) => (
    <>
      <option value={UNALLOCATED} disabled={exclude === UNALLOCATED}>Chưa phân bổ</option>
      {funds.map((f) => <option key={f.id} value={f.id} disabled={f.id === exclude}>{f.name}</option>)}
    </>
  );

  return (
    <Modal open title="Phân bổ / chuyển giữa quỹ" subtitle={`${group.accountName} · không đổi số dư tài khoản, không tính thu / chi`}
      onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Từ" hint={<>Khả dụng: <Money value={available} /></>}>
            <select className="select" value={from} onChange={(e) => setFrom(e.target.value)}>{options(to)}</select>
          </Field>
          <Field label="Đến">
            <select className="select" value={to} onChange={(e) => setTo(e.target.value)}>{options(from)}</select>
          </Field>
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Số tiền" required><MoneyInput value={amount} onChange={setAmount} /></Field>
          <Field label="Ngày"><input type="date" className="input" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
        </div>
        <Field label="Ghi chú"><input className="input" value={note} onChange={(e) => setNote(e.target.value)} /></Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel="Lưu" />
      </form>
    </Modal>
  );
}
