import { useEffect, useState } from "react";

/** Hộp thoại thêm / sửa giao dịch. */
export default function AddTransactionModal({
  open,
  onClose,
  onSubmit,
  cashAccounts,
  defaultDate,
  editingTransaction, // { id, date, amount, note, ownerType, accountFrom/accountTo }
  type = "EXPENSE", // "EXPENSE" | "INCOME"
}) {
  const [date, setDate] = useState(defaultDate);
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [ownerType, setOwnerType] = useState("FAMILY");
  const [account, setAccount] = useState("");

  const isEditing = !!editingTransaction;
  const isIncome = type === "INCOME";

  // Reset form khi mở modal hoặc khi editingTransaction thay đổi
  useEffect(() => {
    if (open) {
      if (editingTransaction) {
        console.log("editingTransaction:", editingTransaction);
        
        setDate(editingTransaction.date || defaultDate);
        setAmount(editingTransaction.amount?.toString() || "");
        setNote(editingTransaction.note || editingTransaction.name || "");
        setOwnerType(editingTransaction.ownerType || "FAMILY");
        
        // Lấy account tuỳ theo type
        const acc = isIncome
          ? (editingTransaction.accountTo || editingTransaction.account_to || editingTransaction.toAccountId)
          : (editingTransaction.accountFrom || editingTransaction.account_from || editingTransaction.fromAccountId);
        setAccount(acc || cashAccounts?.[0]?.id || "");
      } else {
        setDate(defaultDate);
        setAmount("");
        setNote("");
        setOwnerType("FAMILY");
        setAccount(cashAccounts?.[0]?.id || "");
      }
    }
  }, [open, editingTransaction, defaultDate, cashAccounts, isIncome]);

  // Default account khi chưa có
  useEffect(() => {
    if (cashAccounts?.length && !account && !editingTransaction) {
      setAccount(cashAccounts[0].id);
    }
  }, [cashAccounts, account, editingTransaction]);

  if (!open) return null;

  const submit = async (e) => {
    e.preventDefault();
    e.stopPropagation();
    
    if (!date || !amount || !note || !account) return;

    await onSubmit({
      ...(isEditing && { id: editingTransaction.id }),
      date,
      amount: Number(amount),
      note,
      ownerType,
      ...(isIncome ? { accountTo: account } : { accountFrom: account }),
    });
    
    onClose();
  };

  const title = isIncome
    ? (isEditing ? "✏️ Sửa thu nhập" : "➕ Thêm thu nhập")
    : (isEditing ? "✏️ Sửa chi tiêu phát sinh" : "➕ Thêm chi tiêu phát sinh");

  const accountLabel = isIncome ? "Tài khoản nhận" : "Tài khoản chi";
  const ownerLabel = isIncome ? "Người nhận" : "Người chi";

  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
      <div className="bg-white w-[440px] rounded-xl p-5">
        <h3 className="font-semibold mb-4 text-lg">{title}</h3>

        {/* DATE */}
        <label className="block text-sm mb-1">Ngày</label>
        <input
          type="date"
          className="w-full border rounded p-2 mb-3"
          value={date}
          onChange={e => setDate(e.target.value)}
        />

        {/* AMOUNT */}
        <label className="block text-sm mb-1">Số tiền</label>
        <input
          type="text"
          inputMode="numeric"
          className="w-full border rounded p-2 mb-3"
          value={amount ? Number(amount).toLocaleString("vi-VN") : ""}
          onChange={e => {
            const raw = e.target.value.replace(/\D/g, "");
            setAmount(raw);
          }}
          placeholder="0"
        />

        {/* NOTE */}
        <label className="block text-sm mb-1">Nội dung</label>
        <input
          className="w-full border rounded p-2 mb-3"
          value={note}
          onChange={e => setNote(e.target.value)}
        />

        {/* ACCOUNT */}
        <label className="block text-sm mb-1">{accountLabel}</label>
        <select
          className="w-full border rounded p-2 mb-3"
          value={account}
          onChange={e => setAccount(e.target.value)}
        >
          {cashAccounts.map(acc => (
            <option key={acc.id} value={acc.id}>
              {acc.name} ({acc.balance.toLocaleString()}đ)
            </option>
          ))}
        </select>

        {/* OWNER */}
        <label className="block text-sm mb-1">{ownerLabel}</label>
        <select
          className="w-full border rounded p-2 mb-4"
          value={ownerType}
          onChange={e => setOwnerType(e.target.value)}
        >
          <option value="FAMILY">Gia đình</option>
          <option value="HUSBAND">Chồng</option>
          <option value="WIFE">Vợ</option>
        </select>

        <div className="flex justify-end gap-2">
          <button className="px-3 py-1.5 border rounded" onClick={onClose} type="button">
            Huỷ
          </button>
          <button
            className="px-3 py-1.5 bg-indigo-600 text-white rounded"
            onClick={submit}
            type="button"
          >
            Lưu
          </button>
        </div>
      </div>
    </div>
  );
}