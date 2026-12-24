import { useEffect, useState } from "react";
import Modal from "@/components/Modal";
import { Field, FormActions, FormError } from "@/components/manage";
import { describeApiError } from "@/utils/apiErrors";

const MAX = 50;

/** 009 FR-007: đặt nhãn cho một liên kết Gmail (tối đa 50 ký tự; để trống = xóa nhãn). */
export default function LinkLabelModal({ link, onClose, onSave }) {
  const [label, setLabel] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    setLabel(link?.label || "");
    setError(null);
  }, [link]);

  if (!link) return null;

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSave(link.id, label);
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Đổi nhãn" subtitle={link.email || undefined} onClose={busy ? () => {} : onClose} maxWidth="sm:max-w-md">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Nhãn" hint={`${label.length}/${MAX} ký tự · để trống để xóa nhãn`}>
          <input className="input" value={label} maxLength={MAX} autoFocus
            placeholder="Ví dụ: Gmail của mẹ" onChange={(e) => setLabel(e.target.value)} />
        </Field>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} />
      </form>
    </Modal>
  );
}
