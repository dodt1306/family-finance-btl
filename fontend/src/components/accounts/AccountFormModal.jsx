import { useState } from "react";
import Modal from "@/components/Modal";
import { accountApi } from "@/api/api";
import { describeApiError, isVersionConflict } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { Field, FormActions, FormError, MoneyInput } from "@/components/manage";
import { ACCOUNT_TYPES } from "./accountTypes";

/**
 * Thêm / sửa tài khoản (007 US1). Tạo: tên, loại, số dư ban đầu (không tính thu / chi), ngày ghi, ghi chú.
 * Sửa: tên, ghi chú; loại chỉ đổi được khi tài khoản chưa có giao dịch (server kiểm tra).
 */
export default function AccountFormModal({ account, onClose, onSaved }) {
  const toast = useToast();
  const editing = !!account;
  const [name, setName] = useState(account?.name || "");
  const [type, setType] = useState(account?.type || "CASH");
  const [note, setNote] = useState(account?.note || "");
  const [opening, setOpening] = useState("");
  const [openingDate, setOpeningDate] = useState(todayIso());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  const submit = async (e) => {
    e.preventDefault();
    if (!name.trim()) { setError("Vui lòng nhập tên tài khoản."); return; }
    if (!editing && opening !== "" && opening < 0 && type !== "ADVANCE") {
      setError("Chỉ tài khoản tạm ứng được có số dư ban đầu âm.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const saved = editing
        ? await accountApi.update(account.id, { name: name.trim(), note, version: account.version,
            ...(type !== account.type && { type }) })
        : await accountApi.create({ name: name.trim(), type, note, requestId,
            openingBalance: opening === "" ? 0 : opening, openingDate });
      toast.success(editing ? "Đã lưu tài khoản" : `Đã thêm tài khoản "${saved.name}"`);
      onSaved?.(saved);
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
    <Modal open title={editing ? "Sửa tài khoản" : "Thêm tài khoản"} onClose={onClose} maxWidth="sm:max-w-lg">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Tên tài khoản" required>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={120} autoFocus />
        </Field>
        <Field label="Loại" hint={editing ? "Không đổi được loại khi tài khoản đã có giao dịch." : undefined}>
          <select className="select" value={type} onChange={(e) => setType(e.target.value)}>
            {ACCOUNT_TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
          </select>
        </Field>
        {!editing && (
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Số dư ban đầu" hint="Không tính vào thu / chi của tháng.">
              <MoneyInput value={opening} onChange={setOpening} allowNegative={type === "ADVANCE"} />
            </Field>
            <Field label="Ngày ghi số dư">
              <input type="date" className="input" value={openingDate} onChange={(e) => setOpeningDate(e.target.value)} />
            </Field>
          </div>
        )}
        <Field label="Ghi chú">
          <textarea className="input" rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} />
        </Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} submitLabel={editing ? "Lưu" : "Thêm tài khoản"} />
      </form>
    </Modal>
  );
}
