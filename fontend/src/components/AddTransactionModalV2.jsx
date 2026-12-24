import { useEffect, useState, useMemo, useRef, useCallback } from "react";
import { describeApiError } from "@/utils/apiErrors";
import { loanApi } from "@/api/api";

/* =========================
 * INTENT (NGHIỆP VỤ)
 * ========================= */
const TX_INTENT = {
  INCOME: "INCOME",
  EXPENSE: "EXPENSE",
  ALLOCATE_FUND: "ALLOCATE_FUND",
  PAY_DEBT: "PAY_DEBT",
  SAVE_MONEY: "SAVE_MONEY",
  CONTRIBUTE_SALARY: "CONTRIBUTE_SALARY",
};

const TX_INTENT_LABELS = {
  INCOME: "Thu nhập",
  EXPENSE: "Chi tiêu gia đình",
  ALLOCATE_FUND: "Trích tiền vào quỹ",
  SAVE_MONEY: "Gửi tiết kiệm",
  PAY_DEBT: "Trả nợ (ngân hàng / bố mẹ)",
  CONTRIBUTE_SALARY: "Nộp lương về quỹ chung",
};

const DEBT_TAB = {
  DIRECT: "DIRECT",
  FROM_FUND: "FROM_FUND",
};

/* =========================
 * COMPONENT
 * ========================= */
export default function AddTransactionModalV2({
  open,
  onClose,
  onSubmit,

  cashAccounts = [],
  savingsAccounts = [],
  salaryAccounts = [],
  funds = [],
  liabilities = [],

  defaultDate,
  defaultIntent = TX_INTENT.INCOME,
  editingTransaction,
  salaryContributeData = null,
  onShowHistory,
}) {
  /* =========================
   * STATE
   * ========================= */
  const [intent, setIntent] = useState(defaultIntent);
  const [debtTab, setDebtTab] = useState(DEBT_TAB.DIRECT);

  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(defaultDate || "");
  const [note, setNote] = useState("");
  const [ownerType, setOwnerType] = useState("FAMILY");

  const [accountFrom, setAccountFrom] = useState("");
  const [accountTo, setAccountTo] = useState("");

  const [fundId, setFundId] = useState("");
  const [liabilityId, setLiabilityId] = useState("");

  const isEditing = !!editingTransaction;
  const modalRef = useRef(null);
  const [submitError, setSubmitError] = useState(null);

  useEffect(() => {
    if (open) setSubmitError(null);
  }, [open]);

  // Khóa chống ghi trùng: cố định trong một lần mở form, nên bấm Lưu nhiều lần chỉ ghi một giao dịch.
  const requestIdRef = useRef(null);
  if (open && !requestIdRef.current) {
    requestIdRef.current = typeof crypto !== "undefined" && crypto.randomUUID
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(16).slice(2)}`;
  }
  if (!open && requestIdRef.current) {
    requestIdRef.current = null;
  }

  /* =========================
   * ESC KEY & CLICK OUTSIDE
   * ========================= */
  const handleKeyDown = useCallback((e) => {
    if (e.key === "Escape") {
      onClose();
    }
  }, [onClose]);

  const handleBackdropClick = useCallback((e) => {
    if (modalRef.current && !modalRef.current.contains(e.target)) {
      onClose();
    }
  }, [onClose]);

  useEffect(() => {
    if (open) {
      document.addEventListener("keydown", handleKeyDown);
      return () => document.removeEventListener("keydown", handleKeyDown);
    }
  }, [open, handleKeyDown]);

  /* =========================
   * RESET / LOAD EDIT
   * ========================= */
  // Helper: suy ra intent từ transaction
  const deriveIntent = (tx) => {
    if (tx.type === "INCOME") return TX_INTENT.INCOME;
    if (tx.type === "EXPENSE")  {
      if (tx.liabilityId) return TX_INTENT.PAY_DEBT;
      return TX_INTENT.EXPENSE;
    }
    if (tx.type === "TRANSFER") {
      if (tx.fundId) return TX_INTENT.ALLOCATE_FUND;
      // Nếu accountTo là SAVINGS thì là SAVE_MONEY, nếu là CASH thì là CONTRIBUTE_SALARY
      if (tx.toAccount && savingsAccounts.some(a => a.id === tx.toAccount)) return TX_INTENT.SAVE_MONEY;
      if (tx.toAccount && cashAccounts.some(a => a.id === tx.toAccount)) return TX_INTENT.CONTRIBUTE_SALARY;
      return TX_INTENT.SAVE_MONEY;
    }
    return defaultIntent;
  };

  useEffect(() => {
    if (!open) return;

    if (editingTransaction) {
      // Map type từ API sang intent của modal
      const mappedIntent = deriveIntent(editingTransaction);
      setIntent(mappedIntent);
      setDate(editingTransaction.date || defaultDate || "");
      setAmount(editingTransaction.amount?.toString() || "");
      setNote(editingTransaction.note || editingTransaction.description || editingTransaction.name || "");
      setOwnerType(editingTransaction.ownerType || "FAMILY");
      setAccountFrom(editingTransaction.fromAccount || editingTransaction.accountFromId || cashAccounts[0]?.id || "");
      setAccountTo(editingTransaction.toAccount || editingTransaction.accountToId || cashAccounts[0]?.id || "");
      setFundId(editingTransaction.fundId || funds[0]?.id || "");
      setLiabilityId(editingTransaction.liabilityId || liabilities[0]?.id || "");
      // Set debtTab dựa trên fundId: có fundId = FROM_FUND, không có = DIRECT
      setDebtTab(editingTransaction.fundId ? DEBT_TAB.FROM_FUND : DEBT_TAB.DIRECT);
    } else if (salaryContributeData) {
      // Pre-fill cho CONTRIBUTE_SALARY
      setIntent(TX_INTENT.CONTRIBUTE_SALARY);
      setDate(defaultDate || "");
      setAmount(salaryContributeData.amount?.toString() || "");
      setNote("Nộp lương về quỹ chung");
      setOwnerType("FAMILY");
      setAccountFrom(salaryContributeData.salaryAccountId || salaryAccounts[0]?.id || "");
      setAccountTo(cashAccounts.find(a => a.type === "CASH")?.id || cashAccounts[0]?.id || "");
    } else {
      resetForm();
    }
  }, [open, editingTransaction, salaryContributeData, defaultIntent, defaultDate]);

  // Reset accountTo khi intent thay đổi (chỉ khi không editing)
  useEffect(() => {
    if (isEditing) return;
    if (intent === TX_INTENT.SAVE_MONEY) {
      setAccountTo(savingsAccounts[0]?.id || "");
    } else if (intent === TX_INTENT.INCOME) {
      setAccountTo(cashAccounts[0]?.id || "");
    }
  }, [intent, isEditing, savingsAccounts, cashAccounts]);

  const resetForm = () => {
    setIntent(defaultIntent);
    setDebtTab(DEBT_TAB.DIRECT);
    setAmount("");
    setDate(defaultDate || "");
    setNote("");
    setOwnerType("FAMILY");
    setAccountFrom(cashAccounts[0]?.id || "");
    // accountTo: INCOME dùng cashAccounts, SAVE_MONEY dùng savingsAccounts
    setAccountTo(
      defaultIntent === TX_INTENT.SAVE_MONEY 
        ? savingsAccounts[0]?.id || "" 
        : cashAccounts[0]?.id || ""
    );
    setFundId(funds[0]?.id || "");
    setLiabilityId(liabilities[0]?.id || "");
  };

  /* =========================
   * COMPUTED
   * ========================= */
  const selectedLiability = useMemo(
    () => liabilities.find((l) => l.id === liabilityId),
    [liabilities, liabilityId]
  );

  /* =========================
   * KHOẢN VAY CÓ LỊCH (004): gợi ý gốc / lãi, người dùng chỉ cần chọn tài khoản
   * ========================= */
  const isLoan = intent === TX_INTENT.PAY_DEBT && !isEditing && !!selectedLiability?.hasLoanTerms;
  const [loanSuggestion, setLoanSuggestion] = useState(null);
  const [loanPrincipal, setLoanPrincipal] = useState("");
  const [loanInterest, setLoanInterest] = useState("");
  const [loanLoading, setLoanLoading] = useState(false);
  const [loanError, setLoanError] = useState(null);

  useEffect(() => {
    if (!open || !isLoan || !liabilityId || !date) {
      setLoanSuggestion(null);
      return;
    }
    let cancelled = false;
    setLoanLoading(true);
    setLoanError(null);
    loanApi
      .suggestion(liabilityId, date)
      .then((s) => {
        if (cancelled) return;
        setLoanSuggestion(s);
        setLoanPrincipal(String(s?.principal ?? ""));
        setLoanInterest(String(s?.interest ?? ""));
      })
      .catch((e) => { if (!cancelled) setLoanError(describeApiError(e)); })
      .finally(() => { if (!cancelled) setLoanLoading(false); });
    return () => { cancelled = true; };
  }, [open, isLoan, liabilityId, date]);

  const loanTotal = (Number(loanPrincipal) || 0) + (Number(loanInterest) || 0);

  /* =========================
   * BUILD PAYLOAD (QUAN TRỌNG)
   * ========================= */
  const buildPayload = () => {
    const base = {
      date,
      amount: Number(amount),
      note,
      ownerType,
      requestId: requestIdRef.current,
      ...(isEditing && { id: editingTransaction.id }),
      ...(isEditing && editingTransaction.version != null && { expectedVersion: editingTransaction.version }),
    };

    switch (intent) {
      case TX_INTENT.INCOME:
        return {
          ...base,
          intent: "INCOME",
          type: "INCOME",
          accountTo,
        };

      case TX_INTENT.EXPENSE:
        return {
          ...base,
          intent: "EXPENSE",
          type: "EXPENSE",
          accountFrom,
        };

      case TX_INTENT.ALLOCATE_FUND:
        return {
          ...base,
          intent: "ALLOCATE_FUND",
          type: "TRANSFER",
          accountFrom,
          fundId,
        };

      case TX_INTENT.SAVE_MONEY:
        return {
          ...base,
          intent: "SAVE_MONEY",
          type: "TRANSFER",
          accountFrom,
          accountTo,
        };

      case TX_INTENT.PAY_DEBT: {
        // DIRECT: trả từ cash account → type = EXPENSE
        // FROM_FUND: trả từ quỹ → type = TRANSFER, cần fundId và accountId của fund
        // Khoản vay có lịch (004): kèm loan { kỳ, gốc, lãi } → ghi tách 2 giao dịch.
        const loan = isLoan && loanSuggestion?.installmentNo
          ? {
              installmentNo: loanSuggestion.installmentNo,
              principal: Number(loanPrincipal) || 0,
              interest: Number(loanInterest) || 0,
              closingMonth: loanSuggestion.closingMonth,
            }
          : null;
        const debtBase = loan ? { ...base, amount: loanTotal, loan } : base;
        if (debtTab === DEBT_TAB.DIRECT) {
          return {
            ...debtBase,
            intent: "PAY_DEBT",
            type: "EXPENSE",
            accountFrom,
            liabilityId,
          };
        } else {
          const selectedFund = funds.find(f => f.id === fundId);
          return {
            ...debtBase,
            intent: "PAY_DEBT",
            type: "EXPENSE",
            fundId,
            accountFrom: selectedFund?.accountId,
            liabilityId,
          };
        }
      }

      case TX_INTENT.CONTRIBUTE_SALARY:
        return {
          ...base,
          intent: "CONTRIBUTE_SALARY",
          type: "TRANSFER",
          accountFrom,
          accountTo,
        };

      default:
        throw new Error("Invalid intent");
    }
  };

  /* =========================
   * SUBMIT
   * ========================= */
  const handleSubmit = async (e) => {
    e.preventDefault();
    if (isLoan) {
      if (!date || !loanSuggestion?.installmentNo || loanTotal <= 0) return;
    } else if (!date || !amount) {
      return;
    }

    setSubmitError(null);
    try {
      await onSubmit(buildPayload());
      onClose();
    } catch (err) {
      // Ví dụ PERIOD_CLOSED (tháng đã chốt), NEGATIVE_BALANCE, TX_VERSION_CONFLICT: giữ form mở và báo lỗi.
      setSubmitError(describeApiError(err));
    }
  };

  if (!open) return null;

  /* =========================
   * UI
   * ========================= */
  return (
    <div 
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={handleBackdropClick}
    >
      <div 
        ref={modalRef}
        className="bg-white w-full sm:max-w-2xl max-h-[90vh] sm:max-h-[85vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden safe-area-inset-bottom"
      >
        {/* HEADER */}
        <div className="bg-gradient-to-r from-indigo-600 to-purple-600 text-white px-4 sm:px-6 py-4 rounded-t-2xl flex items-center justify-between flex-shrink-0">
          <h2 className="text-lg sm:text-xl font-bold">
            {isEditing ? "Sửa giao dịch" : "Thêm giao dịch"}
          </h2>
          {isEditing && onShowHistory && (
            <button
              type="button"
              onClick={() => onShowHistory(editingTransaction)}
              className="ml-auto mr-2 text-sm px-3 py-1 rounded-lg bg-white/15 hover:bg-white/25"
            >
              🕘 Lịch sử
            </button>
          )}
          <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1 touch-target">
            ✕
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-4 sm:p-6 space-y-4 sm:space-y-6 overflow-y-auto flex-1">
          {submitError && (
            <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
              {submitError}
            </div>
          )}

          {/* INTENT */}
          <select
            value={intent}
            onChange={(e) => setIntent(e.target.value)}
            className="select"
          >
            {Object.entries(TX_INTENT_LABELS).map(([key, label]) => (
              <option key={key} value={key}>
                {label}
              </option>
            ))}
          </select>

          {/* COMMON */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 sm:gap-4">
            <input
              type="text"
              inputMode="numeric"
              placeholder="Số tiền"
              value={isLoan
                ? (loanTotal ? loanTotal.toLocaleString("vi-VN") : "")
                : (amount ? Number(amount).toLocaleString("vi-VN") : "")}
              onChange={(e) => {
                const raw = e.target.value.replace(/\D/g, "");
                setAmount(raw);
              }}
              readOnly={isLoan}
              title={isLoan ? "Tổng = gốc + lãi (sửa ở phần khoản vay bên dưới)" : undefined}
              className={`input ${isLoan ? "bg-slate-50 text-slate-600" : ""}`}
            />
            <input
              type="date"
              value={date}
              onChange={(e) => setDate(e.target.value)}
              className="input"
            />
            <input
              type="text"
              placeholder="Ghi chú"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              className="input sm:col-span-2"
            />
          </div>

          {/* INCOME */}
          {intent === TX_INTENT.INCOME && (
            <select
              value={accountTo}
              onChange={(e) => setAccountTo(e.target.value)}
              className="select"
            >
              <option value="">-- Chọn tài khoản nhận --</option>
              {salaryAccounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name} (Lương) {a.balance?.toLocaleString()}đ
                </option>
              ))}
              {cashAccounts.filter(a => a.type === "CASH").map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name} (Quỹ chung) {a.balance?.toLocaleString()}đ
                </option>
              ))}
            </select>
          )}

          {/* EXPENSE */}
          {intent === TX_INTENT.EXPENSE && (
            <select
              value={accountFrom}
              onChange={(e) => setAccountFrom(e.target.value)}
              className="select"
            >
              {cashAccounts.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.name}
                </option>
              ))}
            </select>
          )}

          {/* ALLOCATE FUND */}
          {intent === TX_INTENT.ALLOCATE_FUND && (
            <>
              <select
                value={accountFrom}
                onChange={(e) => setAccountFrom(e.target.value)}
                className="select"
              >
                {cashAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </select>

              <select
                value={fundId}
                onChange={(e) => setFundId(e.target.value)}
                className="select"
              >
                {funds.map((f) => (
                  <option key={f.id} value={f.id}>
                    {f.name}
                  </option>
                ))}
              </select>

              <div className="text-sm text-blue-600 bg-blue-50 p-3 rounded-lg">
                ⚠️ Gom tiền vào quỹ, chưa phải trả nợ
              </div>
            </>
          )}

          {/* SAVE MONEY */}
          {intent === TX_INTENT.SAVE_MONEY && (
            <>
              <select
                value={accountFrom}
                onChange={(e) => setAccountFrom(e.target.value)}
                className="select"
              >
                {cashAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </select>

              <select
                value={accountTo}
                onChange={(e) => setAccountTo(e.target.value)}
                className="select"
              >
                {savingsAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </select>

              <div className="text-sm text-emerald-600 bg-emerald-50 p-3 rounded-lg">
                💰 Chuyển tiền sang tiết kiệm – không phải chi tiêu
              </div>
            </>
          )}

          {/* PAY DEBT */}
          {intent === TX_INTENT.PAY_DEBT && (
            <>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => setDebtTab(DEBT_TAB.DIRECT)}
                  className={`btn flex-1 ${
                    debtTab === DEBT_TAB.DIRECT
                      ? "bg-purple-100 text-purple-700"
                      : "bg-gray-100 text-gray-600"
                  }`}
                >
                  Trả trực tiếp
                </button>
                <button
                  type="button"
                  onClick={() => setDebtTab(DEBT_TAB.FROM_FUND)}
                  className={`btn flex-1 ${
                    debtTab === DEBT_TAB.FROM_FUND
                      ? "bg-purple-100 text-purple-700"
                      : "bg-gray-100 text-gray-600"
                  }`}
                >
                  Trả từ quỹ
                </button>
              </div>

              {debtTab === DEBT_TAB.DIRECT ? (
                <select
                  value={accountFrom}
                  onChange={(e) => setAccountFrom(e.target.value)}
                  className="select"
                >
                  {cashAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name}
                    </option>
                  ))}
                </select>
              ) : (
                <select
                  value={fundId}
                  onChange={(e) => setFundId(e.target.value)}
                  className="select"
                >
                  {/* 007 FR-035: quỹ đang khóa không nhận khoản chi (trả nợ từ quỹ). */}
                  {funds.filter((f) => !f.locked).map((f) => (
                    <option key={f.id} value={f.id}>
                      {f.name}
                    </option>
                  ))}
                </select>
              )}

              <select
                value={liabilityId}
                onChange={(e) => setLiabilityId(e.target.value)}
                className="select"
              >
                {liabilities.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.name}
                  </option>
                ))}
              </select>

              {selectedLiability && (
                <div className="text-sm text-red-600 bg-red-50 p-3 rounded-lg">
                  Dư nợ còn lại:{" "}
                  {selectedLiability.remainingAmount?.toLocaleString()} ₫
                </div>
              )}

              {isLoan && (
                <div className="rounded-lg border border-indigo-200 bg-indigo-50/60 p-3 space-y-2">
                  {loanLoading && <p className="text-sm text-slate-500">Đang tính số phải trả…</p>}
                  {loanError && <p role="alert" className="text-sm text-rose-600">{loanError}</p>}
                  {!loanLoading && loanSuggestion && !loanSuggestion.installmentNo && (
                    <p className="text-sm text-emerald-700">Khoản vay đã trả hết lịch.</p>
                  )}
                  {!loanLoading && loanSuggestion?.installmentNo && (
                    <>
                      <div className="text-sm text-indigo-800 font-semibold">
                        Kỳ {loanSuggestion.installmentNo} · hạn{" "}
                        {new Date(loanSuggestion.dueDate).toLocaleDateString("vi-VN")}
                        {loanSuggestion.partial ? " · trả nốt phần còn thiếu" : ""}
                        {loanSuggestion.status === "OVERDUE" ? ` · quá hạn ${loanSuggestion.overdueDays} ngày` : ""}
                      </div>
                      {loanSuggestion.currentMonthAlreadyPaid && (
                        <div className="text-xs text-amber-700 bg-amber-50 border border-amber-200 rounded px-2 py-1">
                          Kỳ của tháng này đã trả — số gợi ý là kỳ tiếp theo.
                        </div>
                      )}
                      <div className="grid grid-cols-2 gap-2">
                        <label className="text-xs text-slate-600">
                          Gốc
                          <input
                            type="text"
                            inputMode="numeric"
                            value={loanPrincipal ? Number(loanPrincipal).toLocaleString("vi-VN") : "0"}
                            onChange={(e) => setLoanPrincipal(e.target.value.replace(/\D/g, ""))}
                            className="input mt-1"
                          />
                        </label>
                        <label className="text-xs text-slate-600">
                          Lãi
                          <input
                            type="text"
                            inputMode="numeric"
                            value={loanInterest ? Number(loanInterest).toLocaleString("vi-VN") : "0"}
                            onChange={(e) => setLoanInterest(e.target.value.replace(/\D/g, ""))}
                            className="input mt-1"
                          />
                        </label>
                      </div>
                      <div className="flex justify-between text-sm">
                        <span className="text-slate-600">Tổng phải trả</span>
                        <span className="font-bold text-indigo-800">{loanTotal.toLocaleString("vi-VN")} ₫</span>
                      </div>
                      <p className="text-[11px] text-slate-500">
                        Chỉ phần gốc trừ dư nợ; phần lãi tính vào chi tháng {loanSuggestion.closingMonth}.
                      </p>
                    </>
                  )}
                </div>
              )}
            </>
          )}

          {/* CONTRIBUTE SALARY */}
          {intent === TX_INTENT.CONTRIBUTE_SALARY && (
            <>
              <select
                value={accountFrom}
                onChange={(e) => setAccountFrom(e.target.value)}
                className="select"
              >
                <option value="">-- Chọn tài khoản lương --</option>
                {salaryAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name} ({a.balance?.toLocaleString()}đ)
                  </option>
                ))}
              </select>

              <select
                value={accountTo}
                onChange={(e) => setAccountTo(e.target.value)}
                className="select"
              >
                <option value="">-- Chọn quỹ chung --</option>
                {cashAccounts.filter(a => a.type === "CASH").map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name} ({a.balance?.toLocaleString()}đ)
                  </option>
                ))}
              </select>

              <div className="text-sm text-violet-600 bg-violet-50 p-3 rounded-lg">
                💼 Nộp tiền lương còn lại về quỹ chung gia đình
              </div>
            </>
          )}

          {/* FOOTER */}
          <div className="flex flex-col-reverse sm:flex-row sm:justify-end gap-3 pt-4 border-t">
            <button type="button" onClick={onClose} className="btn w-full sm:w-auto border border-slate-300 hover:bg-gray-50">
              Hủy
            </button>
            <button
              type="submit"
              className="btn btn-primary w-full sm:w-auto"
            >
              Lưu
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
