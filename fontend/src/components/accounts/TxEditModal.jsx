import { useState } from "react";
import Modal from "@/components/Modal";
import { transactionApi } from "@/api/api";
import { describeApiError, notifyFundWarnings } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError, MoneyInput } from "@/components/manage";
import { TX_TYPE_LABEL } from "./accountTypes";

/**
 * Sửa một giao dịch thuộc tháng đang mở từ lịch sử tài khoản (007 US2/AC6): số tiền, ngày, ghi chú.
 * Ghi qua POST /api/transactions kèm expectedVersion; sổ cái ghi bút toán đảo + thay thế, lịch sử cũ giữ nguyên.
 */
export default function TxEditModal({ tx, onClose, onSaved }) {
  const toast = useToast();
  const [amount, setAmount] = useState(tx.amount);
  const [date, setDate] = useState(tx.date);
  const [note, setNote] = useState(tx.note || "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  const submit = async (e) => {
    e.preventDefault();
    if (!amount || amount <= 0) { setError("Số tiền phải lớn hơn 0."); return; }
    setBusy(true);
    setError(null);
    try {
      const res = await transactionApi.save({
        id: tx.id, expectedVersion: tx.version, requestId,
        type: tx.type, amount: Number(amount), date, closingMonth: date.slice(0, 7),
        accountFrom: tx.accountFrom, accountTo: tx.accountTo, fundId: tx.fundId,
        ownerType: tx.ownerType || "FAMILY", note, source: "MANUAL",
      });
      notifyFundWarnings(res, toast);
      toast.success("Đã sửa giao dịch");
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title={`Sửa ${(TX_TYPE_LABEL[tx.type] || tx.type).toLowerCase()}`}
      subtitle="Lịch sử cũ được giữ: sổ cái ghi bút toán hủy + bút toán mới." onClose={onClose} maxWidth="sm:max-w-md">
      <form onSubmit={submit} className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Số tiền" required><MoneyInput value={amount} onChange={setAmount} /></Field>
          <Field label="Ngày"><input type="date" className="input" value={date} onChange={(e) => setDate(e.target.value)} /></Field>
        </div>
        <Field label="Ghi chú"><input className="input" value={note} onChange={(e) => setNote(e.target.value)} /></Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} />
      </form>
    </Modal>
  );
}
