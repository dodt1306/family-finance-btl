import { useMemo, useState } from "react";
import Modal from "@/components/Modal";
import { fundApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { todayIso } from "@/utils/loan";
import { useToast } from "@/contexts/ToastContext";
import { FormActions, FormError, Money, MoneyInput } from "@/components/manage";

/**
 * Phân bổ ban đầu (007 FR-034a): chia phần chưa phân bổ vào nhiều quỹ trong một lần lưu.
 * Chặn lưu khi tổng vượt phần chưa phân bổ.
 */
export default function InitialAllocationModal({ group, onClose, onSaved }) {
  const toast = useToast();
  const funds = group.funds.filter((f) => !f.closed);
  const [amounts, setAmounts] = useState({});
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [requestId] = useState(() => (crypto?.randomUUID ? crypto.randomUUID() : String(Date.now())));

  const total = useMemo(() => Object.values(amounts).reduce((s, v) => s + (Number(v) || 0), 0), [amounts]);
  const remaining = group.unallocated - total;

  const submit = async (e) => {
    e.preventDefault();
    const lines = funds.filter((f) => Number(amounts[f.id]) > 0)
      .map((f) => ({ fromFundId: null, toFundId: f.id, amount: Number(amounts[f.id]) }));
    if (lines.length === 0) { setError("Nhập số tiền cho ít nhất một quỹ."); return; }
    if (remaining < 0) { setError("Tổng phân bổ vượt phần chưa phân bổ."); return; }
    setBusy(true);
    setError(null);
    try {
      await fundApi.move({ accountId: group.accountId, date: todayIso(), note: "Phân bổ ban đầu", lines, requestId });
      toast.success(`Đã phân bổ vào ${lines.length} quỹ`);
      onSaved?.();
      onClose();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open title="Phân bổ ban đầu" subtitle={`${group.accountName} · chia phần chưa phân bổ vào các quỹ trong một lần`}
      onClose={onClose} maxWidth="sm:max-w-xl">
      <form onSubmit={submit} className="space-y-4">
        <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-white">
          {funds.map((f) => (
            <li key={f.id} className="flex flex-col gap-2 px-3 py-2 sm:flex-row sm:items-center">
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium text-slate-800">{f.name}</p>
                <p className="text-xs text-slate-500">Hiện có <Money value={f.balance} /></p>
              </div>
              <div className="sm:w-48">
                <MoneyInput aria-label={`Số tiền cho ${f.name}`} value={amounts[f.id] ?? ""}
                  onChange={(v) => setAmounts((m) => ({ ...m, [f.id]: v }))} />
              </div>
            </li>
          ))}
        </ul>
        <div className={`grid grid-cols-2 gap-3 rounded-xl px-3 py-2 text-sm ${remaining < 0 ? "bg-rose-50 text-rose-800" : "bg-slate-100 text-slate-700"}`}>
          <span>Đang phân bổ: <b><Money value={total} /></b></span>
          <span className="text-right">Còn lại chưa phân bổ: <b><Money value={remaining} /></b></span>
        </div>
        <FormError message={error} />
        <FormActions onCancel={onClose} busy={busy} disabled={remaining < 0 || total <= 0} submitLabel="Phân bổ" />
      </form>
    </Modal>
  );
}
