import { useState } from "react";
import Modal from "@/components/Modal";
import { fundApi } from "@/api/api";
import { describeApiError, isVersionConflict } from "@/utils/apiErrors";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError, MoneyInput } from "@/components/manage";
import { FUND_TYPES } from "./fundTypes";

/** Tạo / sửa quỹ (007 FR-033): tên, loại, tài khoản chứa (khi tạo), mục tiêu, ghi chú. */
export default function FundFormModal({ fund, accounts, defaultAccountId, onClose, onSaved }) {
  const toast = useToast();
  const editing = !!fund;
  const [name, setName] = useState(fund?.name || "");
  const [type, setType] = useState(fund?.type || "GENERAL");
  const [accountId, setAccountId] = useState(defaultAccountId || accounts?.[0]?.accountId || "");
  const [target, setTarget] = useState(fund?.targetAmount ?? "");
  const [note, setNote] = useState(fund?.note || "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const submit = async (e) => {
    e.preventDefault();
    if (!name.trim()) { setError("Vui lòng nhập tên quỹ."); return; }
    if (!editing && !accountId) { setError("Chọn tài khoản chứa quỹ."); return; }
    setBusy(true);
    setError(null);
    try {
      const body = { name: name.trim(), type, note, targetAmount: target === "" || target === 0 ? null : target };
      if (editing) await fundApi.update(fund.id, { ...body, version: fund.version });
      else await fundApi.create({ ...body, accountId });
      toast.success(editing ? "Đã lưu quỹ" : `Đã tạo quỹ "${name.trim()}"`);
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
    <Modal open title={editing ? "Sửa quỹ" : "Tạo quỹ"} onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Tên quỹ" required>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} autoFocus />
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Loại">
            <select className="select" value={type} onChange={(e) => setType(e.target.value)}>
              {FUND_TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
            </select>
          </Field>
          {!editing && (
            <Field label="Tài khoản chứa" required>
              <select className="select" value={accountId} onChange={(e) => setAccountId(e.target.value)}>
                <option value="">— Chọn —</option>
                {(accounts || []).map((a) => <option key={a.accountId} value={a.accountId}>{a.accountName}</option>)}
              </select>
            </Field>
          )}
        </div>
        <Field label="Mục tiêu (tùy chọn)" hint="Để trống nếu quỹ không có mục tiêu.">
          <MoneyInput value={target} onChange={setTarget} />
        </Field>
        <Field label="Ghi chú">
          <textarea className="input" rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} />
        </Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel={editing ? "Lưu" : "Tạo quỹ"} />
      </form>
    </Modal>
  );
}
