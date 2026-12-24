import { useEffect, useState } from "react";

/** Hộp thoại ghi khoản chi thủ công. */
export default function AddManualExpenseModal({
  open,
  onClose,
  onSubmit,
  cashAccounts,
  defaultDate,
  editingExpense, // { id, date, amount, note, ownerType, accountFrom }
}) {
  const [date, setDate] = useState(defaultDate);
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [ownerType, setOwnerType] = useState("FAMILY");
  const [accountFrom, setAccountFrom] = useState("");

  const isEditing = !!editingExpense;

  // Reset form khi mở modal hoặc khi editingExpense thay đổi
  useEffect(() => {
    if (open) {
      if (editingExpense) {
        // Debug: xem cấu trúc dữ liệu từ API
        console.log("editingExpense:", editingExpense);
        
        setDate(editingExpense.date || defaultDate);
        setAmount(editingExpense.amount?.toString() || "");
        // API có thể trả về "note" hoặc "name"
        setNote(editingExpense.note || editingExpense.name || "");
        setOwnerType(editingExpense.ownerType || "FAMILY");
        // API có thể trả về "accountFrom" hoặc "account_from" hoặc "fromAccountId"
        setAccountFrom(
          editingExpense.accountFrom || 
          editingExpense.account_from || 
          editingExpense.fromAccountId ||
          cashAccounts?.[0]?.id || 
          ""
        );
      } else {
        setDate(defaultDate);
        setAmount("");
        setNote("");
        setOwnerType("FAMILY");
        setAccountFrom(cashAccounts?.[0]?.id || "");
      }
    }
  }, [open, editingExpense, defaultDate, cashAccounts]);

  // Default account khi chưa có
  useEffect(() => {
    if (cashAccounts?.length && !accountFrom && !editingExpense) {
      setAccountFrom(cashAccounts[0].id);
    }
  }, [cashAccounts, accountFrom, editingExpense]);

  if (!open) return null;

  const submit = async (e) => {
    e.preventDefault();
    e.stopPropagation();
    
    console.log("Before submit - scrollY:", window.scrollY);
    
    if (!date || !amount || !note || !accountFrom) return;

    await onSubmit({
      ...(isEditing && { id: editingExpense.id }),
      date,
      amount: Number(amount),
      note,
      ownerType,
      accountFrom,
    });

    console.log("After submit - scrollY:", window.scrollY);
    
    onClose();
    
    console.log("After close - scrollY:", window.scrollY);
  };

  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
      <div className="bg-white w-[440px] rounded-xl p-5">
        <h3 className="font-semibold mb-4 text-lg">
          {isEditing ? "✏️ Sửa chi tiêu phát sinh" : "➕ Thêm chi tiêu phát sinh"}
        </h3>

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
          type="number"
          className="w-full border rounded p-2 mb-3"
          value={amount}
          onChange={e => setAmount(e.target.value)}
        />

        {/* NOTE */}
        <label className="block text-sm mb-1">Nội dung</label>
        <input
          className="w-full border rounded p-2 mb-3"
          value={note}
          onChange={e => setNote(e.target.value)}
        />

        {/* ACCOUNT FROM */}
        <label className="block text-sm mb-1">Tài khoản chi</label>
        <select
          className="w-full border rounded p-2 mb-3"
          value={accountFrom}
          onChange={e => setAccountFrom(e.target.value)}
        >
          {cashAccounts.map(acc => (
            <option key={acc.id} value={acc.id}>
              {acc.name} ({acc.balance.toLocaleString()}đ)
            </option>
          ))}
        </select>

        {/* OWNER */}
        <label className="block text-sm mb-1">Người chi</label>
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
