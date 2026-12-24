import { useState } from "react";
import Modal from "@/components/Modal";
import { liabilityApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError, MoneyInput } from "@/components/manage";

/** Thêm khoản nợ không lịch (007 FR-025): vay bố mẹ, người quen... Chỉ ghi số nợ. */
export default function DebtFormModal({ onClose, onSaved }) {
  const toast = useToast();
  const [name, setName] = useState("");
  const [creditorType, setCreditorType] = useState("PARENTS");
  const [amount, setAmount] = useState("");
  const [startDate, setStartDate] = useState(todayIso());
  const [dueDate, setDueDate] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  const submit = async (e) => {
    e.preventDefault();
    if (!name.trim()) { setError("Vui lòng nhập tên khoản nợ."); return; }
    // 013: cho phép 0 (khoản trả sau tạo trước, gắn đơn hàng sau); chỉ chặn ô trống và số âm.
    if (amount === "" || amount == null || Number.isNaN(Number(amount))) { setError("Vui lòng nhập số tiền (có thể là 0)."); return; }
    if (Number(amount) < 0) { setError("Số tiền không được âm."); return; }
    setBusy(true);
    setError(null);
    try {
      await liabilityApi.create({ name: name.trim(), creditorType, amount, startDate, dueDate: dueDate || null, note, requestId });
      toast.success(`Đã thêm khoản nợ "${name.trim()}"`);
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Thêm khoản nợ khác" subtitle="Vay bố mẹ, người quen… không có lịch trả cố định." onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Tên khoản nợ" required>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} autoFocus placeholder="Vay bố mẹ sửa nhà" />
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Chủ nợ">
            <select className="select" value={creditorType} onChange={(e) => setCreditorType(e.target.value)}>
              <option value="PARENTS">Bố mẹ</option>
              <option value="PERSON">Cá nhân</option>
              <option value="BANK">Ngân hàng</option>
            </select>
          </Field>
          <Field label="Số tiền" required><MoneyInput value={amount} onChange={setAmount} /></Field>
          <Field label="Ngày vay"><input type="date" className="input" value={startDate} onChange={(e) => setStartDate(e.target.value)} /></Field>
          <Field label="Ngày hẹn trả (tùy chọn)"><input type="date" className="input" value={dueDate} onChange={(e) => setDueDate(e.target.value)} /></Field>
        </div>
        <Field label="Ghi chú"><textarea className="input" rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} /></Field>
        <p className="rounded-lg bg-slate-100 px-3 py-2 text-xs text-slate-600">
          Chỉ ghi số nợ. Nếu tiền vay đã vào một tài khoản, hãy ghi giao dịch riêng cho tài khoản đó.
          Có thể nhập 0 (ví dụ ví trả sau Shopee) rồi gắn đơn hàng sau.
        </p>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel="Thêm khoản nợ" />
      </form>
    </Modal>
  );
}
