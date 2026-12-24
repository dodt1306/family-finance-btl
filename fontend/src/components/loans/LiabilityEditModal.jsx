import { useState } from "react";
import Modal from "@/components/Modal";
import { liabilityApi } from "@/api/api";
import { describeApiError, isVersionConflict } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError } from "@/components/manage";

/** Sửa thông tin chung khoản nợ (007 FR-026): không đổi số tiền, lịch trả hay lịch sử. */
export default function LiabilityEditModal({ item, onClose, onSaved }) {
  const toast = useToast();
  const [name, setName] = useState(item.name || "");
  const [note, setNote] = useState(item.note || "");
  const [dueDate, setDueDate] = useState(item.dueDate || "");
  const [lender, setLender] = useState(item.lender || "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const submit = async (e) => {
    e.preventDefault();
    if (!name.trim()) { setError("Vui lòng nhập tên."); return; }
    setBusy(true);
    setError(null);
    try {
      await liabilityApi.update(item.liabilityId, {
        name: name.trim(), note, dueDate: dueDate || null, version: item.version,
        ...(item.hasLoanTerms && { lender }),
      });
      toast.success("Đã lưu thông tin khoản nợ");
      onSaved?.();
      onClose();
    } catch (err) {
      if (isVersionConflict(err)) {
        // 007 FR-008: người khác vừa sửa: đóng form, báo và để trang tải lại.
        toast.info("Dữ liệu đã thay đổi bởi người khác, đã tải lại.");
        onSaved?.();
        onClose();
        return;
      }
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Sửa thông tin khoản nợ" subtitle="Không thay đổi số tiền, lịch trả hay lịch sử." onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Tên" required><input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} /></Field>
        <div className="grid gap-4 sm:grid-cols-2">
          {item.hasLoanTerms
            ? <Field label="Đơn vị cho vay"><input className="input" value={lender} onChange={(e) => setLender(e.target.value)} maxLength={120} /></Field>
            : <Field label="Ngày hẹn trả"><input type="date" className="input" value={dueDate} onChange={(e) => setDueDate(e.target.value)} /></Field>}
        </div>
        <Field label="Ghi chú"><textarea className="input" rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} /></Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} />
      </form>
    </Modal>
  );
}
