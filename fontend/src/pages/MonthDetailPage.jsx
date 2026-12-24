import { useCallback, useEffect, useState } from "react";
import { useMonth } from "@/hooks/useMonth";
import { useAuth } from "@/contexts/AuthContext";
import { formatVND } from "@/utils/money";
import { advanceApi } from "@/api/api";
import AddTransactionModalV2 from "@/components/AddTransactionModalV2";
import ConfirmDeleteModal from "@/components/ConfirmDeleteModal";
import AdvanceDetailModal from "@/components/AdvanceDetailModal";
import AdvanceRepayModal from "@/components/advance/AdvanceRepayModal";
import TransactionHistoryModal from "@/components/TransactionHistoryModal";
import MonthClosingPanel from "@/components/MonthClosingPanel";
import AdjustTransactionModal from "@/components/AdjustTransactionModal";
import UndoAdjustmentModal from "@/components/UndoAdjustmentModal";
import { describeApiError } from "@/utils/apiErrors";
import { useRecurringSuggestions } from "@/hooks/useRecurringSuggestions";
import SuggestionAcceptModal from "@/components/SuggestionAcceptModal";

// Section components
import AccountBalanceSection from "@/components/sections/AccountBalanceSection";
import IncomeSection from "@/components/sections/IncomeSection";
import SalaryAllocationSection from "@/components/sections/SalaryAllocationSection";
import AdvanceSection from "@/components/sections/AdvanceSection";
import FixedExpenseSection from "@/components/sections/FixedExpenseSection";
import ManualExpenseSection from "@/components/sections/ManualExpenseSection";
import PriorPeriodAdjustmentSection from "@/components/sections/PriorPeriodAdjustmentSection";
import CreditPurchaseSection from "@/components/sections/CreditPurchaseSection";
import LoanInterestLine from "@/components/sections/LoanInterestLine";
import VoidedTransactionsSection from "@/components/sections/VoidedTransactionsSection";
import RecurringSuggestionsPanel from "@/components/sections/RecurringSuggestionsPanel";
import SidePanel from "@/components/SidePanel";
import Modal from "@/components/Modal";
import NotificationBell from "@/components/NotificationBell";
import { useToast } from "@/contexts/ToastContext";

const TX_INTENT = {
  INCOME: "INCOME",
  EXPENSE: "EXPENSE",
  ALLOCATE_FUND: "ALLOCATE_FUND",
  SAVE_MONEY: "SAVE_MONEY",
  PAY_DEBT: "PAY_DEBT",
  CONTRIBUTE_SALARY: "CONTRIBUTE_SALARY",
};

/** Trang Chi tiết tháng: thu, chi, tạm ứng, chốt sổ. */
export default function MonthDetailPage({ initialMonth } = {}) {
  const { user, logout } = useAuth();
  const [openTransactionModal, setOpenTransactionModal] = useState(false);
  const [editingTransaction, setEditingTransaction] = useState(null);
  const [defaultIntent, setDefaultIntent] = useState(TX_INTENT.EXPENSE);
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [salaryContributeData, setSalaryContributeData] = useState(null);
  const [repayAdvance, setRepayAdvance] = useState(null);
  const [showAdvanceDetail, setShowAdvanceDetail] = useState(false);
  const [selectedAdvanceAccount, setSelectedAdvanceAccount] = useState(null);
  const [historyTarget, setHistoryTarget] = useState(null);
  // Tháng đã khóa: sửa / xóa đi qua điều chỉnh ghi vào tháng đang mở (US4).
  const [adjustTarget, setAdjustTarget] = useState(null);
  const [undoTarget, setUndoTarget] = useState(null);
  // Lỗi / thông báo nhất thời -> góc dưới trái (ToastContext).
  const toast = useToast();
  const setPageError = useCallback((m) => { if (m) toast.error(m); }, [toast]);
  // Ngăn thông báo (chuông), chốt sổ, chi tiết mua trả sau.
  const [suggestionsOpen, setSuggestionsOpen] = useState(false);
  const [closingOpen, setClosingOpen] = useState(false);
  const [creditOpen, setCreditOpen] = useState(false);
  // 005: gợi ý cố định đang mở hộp thoại "Sửa rồi đồng ý".
  const [acceptTarget, setAcceptTarget] = useState(null);

  const today = new Date().toISOString().slice(0, 10);

  // Month navigation
  const [currentMonth, setCurrentMonth] = useState(initialMonth || today.slice(0, 7));
  // 008 FR-009: mở từ trang Biểu đồ (bấm một tháng) thì chuyển sang đúng tháng đó.
  useEffect(() => { if (initialMonth) setCurrentMonth(initialMonth); }, [initialMonth]);
  const monthNames = ["Tháng 1", "Tháng 2", "Tháng 3", "Tháng 4", "Tháng 5", "Tháng 6", "Tháng 7", "Tháng 8", "Tháng 9", "Tháng 10", "Tháng 11", "Tháng 12"];
  const monthDate = new Date(currentMonth + "-01");
  const monthIndex = monthDate.getMonth();
  const year = monthDate.getFullYear();

  const prevMonth = () => {
    let m = monthIndex - 1, y = year;
    if (m < 0) { m = 11; y--; }
    setCurrentMonth(`${y}-${String(m + 1).padStart(2, "0")}`);
  };
  const nextMonth = () => {
    let m = monthIndex + 1, y = year;
    if (m > 11) { m = 0; y++; }
    setCurrentMonth(`${y}-${String(m + 1).padStart(2, "0")}`);
  };

  // Data from useMonth hook
  // 010 FR-042: luôn theo gia đình của người đang đăng nhập (Dashboard chỉ hiện khi đã có gia đình).
  const familyId = user?.familyId;
  const {
    loading,
    recurringIncomes, recurringExpenses, recurringFundAllocations, recurringDebtPayments,
    manualIncomes, manualExpenses, manualFundAllocations, manualDebtPayments,
    manualSavingsTransfers, manualSalaryContributions, manualAdvanceRepays,
    cashAccounts, savingsAccounts, advanceAccounts, salaryAccounts,
    salaryAllocations, totalSalaryContributed,
    funds, liabilities, addTransaction, deleteTransaction,
    summary, periodStatus, isLocked, adjustmentTransactions, adjustments, reloadAll,
  } = useMonth({ month: currentMonth, familyId });

  // 005: gợi ý thu chi cố định (mọi tháng) — đồng ý xong thì tải lại số liệu tháng.
  const suggestions = useRecurringSuggestions({ onChanged: reloadAll });
  const { reload: reloadSuggestions } = suggestions;
  // Số liệu tháng thay đổi (thêm / sửa / hủy / điều chỉnh giao dịch) → gợi ý có thể quay lại (FR-019).
  useEffect(() => { reloadSuggestions(); }, [summary, reloadSuggestions]);
  const monthSuggestions = suggestions.items.filter((s) => s.month === currentMonth);
  // Lỗi khi đồng ý / bỏ qua gợi ý -> thông báo góc dưới trái.
  const { error: suggestionError, setError: setSuggestionError } = suggestions;
  useEffect(() => {
    if (suggestionError) {
      toast.error(suggestionError);
      setSuggestionError(null);
    }
  }, [suggestionError, setSuggestionError, toast]);

  // Chuông: mỗi loại việc cần làm là một thông báo ngắn; bấm để mở popup chi tiết.
  // Thêm loại mới (ví dụ tháng trước chưa chốt sổ, sắp tới kỳ trả nợ) bằng cách thêm phần tử vào mảng này.
  const notifications = [];
  if (suggestions.items.length > 0) {
    const n = suggestions.items.length;
    const older = suggestions.items.filter((x) => x.month !== suggestions.currentMonth).length;
    const parts = [];
    if (suggestions.totalIncome) parts.push(`thu +${formatVND(suggestions.totalIncome)}`);
    if (suggestions.totalExpense) parts.push(`chi −${formatVND(suggestions.totalExpense)}`);
    if (older) parts.push(`${older} của tháng trước`);
    notifications.push({
      id: "recurring-suggestions",
      icon: "🔁",
      tone: "amber",
      title: `${n} khoản thu chi cố định chờ xác nhận`,
      subtitle: parts.join(" · "),
      count: n,
      onOpen: () => setSuggestionsOpen(true),
    });
  }
  // Đồng ý một chạm từ khu "Cố định"; gợi ý cần chọn lại tài khoản / tháng thì mở hộp thoại.
  const acceptSuggestion = (s) => {
    const needsModal = s.needsTarget || (s.periodClosed && s.month !== suggestions.currentMonth);
    if (needsModal) return setAcceptTarget(s);
    return suggestions.quickAccept(s)
      .then(() => toast.success(`Đã ghi "${s.name}" ${s.kind === "INCOME" ? "+" : "−"}${formatVND(s.amount)}`))
      .catch(() => { /* lỗi hiện qua thông báo */ });
  };
  const isSuggestionBusy = (s) =>
    suggestions.busyKey === "ALL" || suggestions.busyKey === suggestions.keyOf(s);

  // 011 FR-020: mỗi lần hoàn trả trong tháng trả cho những khoản nào. Lỗi thì bỏ qua, không chặn trang.
  // Hook phải đứng TRƯỚC `if (loading) return null` (quy tắc hook của React).
  const [advanceRepayments, setAdvanceRepayments] = useState({});
  const loadAdvanceRepayments = useCallback(() => {
    advanceApi.monthRepayments(currentMonth)
      .then((d) => setAdvanceRepayments(d?.byTransaction || {}))
      .catch(() => setAdvanceRepayments({}));
  }, [currentMonth]);
  useEffect(() => { loadAdvanceRepayments(); }, [loadAdvanceRepayments, summary]);

  if (loading) return null;

  const LOCKED_HINT = "Tháng này đã chốt: không thêm, sửa hay xóa trực tiếp được. Bấm vào một giao dịch để điều chỉnh (ghi vào tháng đang mở).";

  // Handlers
  const handleOpenModal = (intent, transaction = null) => {
    setDefaultIntent(intent);
    setEditingTransaction(transaction);
    setSalaryContributeData(null);
    setOpenTransactionModal(true);
  };

  // Tháng đã khóa: thêm bị chặn, sửa = điều chỉnh có thay thế, ✕ = điều chỉnh chỉ hủy (T051).
  const addHandler = (intent) => (isLocked ? setPageError(LOCKED_HINT) : handleOpenModal(intent));
  const editHandler = (intent, item) =>
    isLocked ? setAdjustTarget({ transaction: item, mode: "replace" }) : handleOpenModal(intent, item);
  const deleteHandler = (intent, item) =>
    isLocked ? setAdjustTarget({ transaction: item, mode: "void" }) : setDeleteTarget({ ...item, _intent: intent });

  const runSafely = async (fn) => {
    setPageError(null);
    try {
      await fn();
      return true;
    } catch (err) {
      setPageError(describeApiError(err));
      return false;
    }
  };

  const handleOpenSalaryContribute = (salaryAccountId, amount) => {
    if (isLocked) {
      setPageError(LOCKED_HINT);
      return;
    }
    setDefaultIntent(TX_INTENT.CONTRIBUTE_SALARY);
    setEditingTransaction(null);
    setSalaryContributeData({ salaryAccountId, amount });
    setOpenTransactionModal(true);
  };

  const handleCloseModal = () => {
    setOpenTransactionModal(false);
    setEditingTransaction(null);
    setSalaryContributeData(null);
  };

  // 011: hộp "Chi tiết" tự tải khoản tạm ứng kèm trạng thái (advanceApi.items).
  const handleViewAdvanceDetails = (account) => {
    setSelectedAdvanceAccount(account);
    setShowAdvanceDetail(true);
  };

  const handleCloseAdvanceDetail = () => {
    setShowAdvanceDetail(false);
    setSelectedAdvanceAccount(null);
  };

  const openRepay = (account, preselect) =>
    isLocked ? setPageError(LOCKED_HINT) : setRepayAdvance({ account, preselect });

  const handleRepayDone = async () => {
    setRepayAdvance(null);
    await reloadAll();
    loadAdvanceRepayments();
  };

  // Computed totals
  const totalRecurringIncome = recurringIncomes.reduce((s, i) => s + i.amount, 0);
  const totalRecurringExpense = recurringExpenses.reduce((s, i) => s + i.amount, 0);
  const totalRecurringFund = recurringFundAllocations.reduce((s, i) => s + i.amount, 0);
  const totalRecurringDebt = recurringDebtPayments.reduce((s, i) => s + i.amount, 0);

  const totalManualIncome = manualIncomes.reduce((s, i) => s + i.amount, 0);
  const totalManualExpense = manualExpenses.reduce((s, i) => s + i.amount, 0);
  const totalManualFund = manualFundAllocations.reduce((s, i) => s + i.amount, 0);
  const totalManualDebt = manualDebtPayments.reduce((s, i) => s + i.amount, 0);
  const totalManualSavings = manualSavingsTransfers.reduce((s, i) => s + i.amount, 0);
  const totalManualAdvanceRepay = manualAdvanceRepays.reduce((s, t) => s + t.amount, 0);

  // 008 research R4: bốn con số tiêu đề đọc từ summary.flow (fn_month_flow) — cùng công thức với trang Biểu đồ.
  // Không còn tự cộng từ danh sách mục (tránh hai công thức lệch nhau). Thiếu flow thì hiện "—".
  const flow = summary?.flow;
  if (!loading && !flow) console.warn("summary.flow missing");
  const computedIncome = flow ? flow.income : null;
  const computedExpense = flow ? flow.expense : null;
  const computedTransfer = flow ? flow.allocation : null;
  const computedSpendable = flow ? flow.remaining : null;
  // Còn lại sau khi trừ cả mua trả sau phát sinh trong tháng (chưa tính vào chi, sẽ phải trả).
  const creditPurchases = summary?.creditPurchases ?? 0;
  const remainingAfterCredit = flow ? flow.remainingAfterCredit : null;

  // Helper: get account info
  const getAccountInfo = (id) => [...cashAccounts, ...salaryAccounts, ...advanceAccounts, ...savingsAccounts].find(a => a.id === id);

  // Gợi ý cố định: mô tả tài khoản / quỹ / khoản nợ để đồng ý mà không cần mở chi tiết.
  const describeTarget = (s) => {
    const acc = (id) => getAccountInfo(id)?.name;
    const fund = funds?.find((f) => f.id === s.fundId)?.name;
    const debt = liabilities?.find((l) => l.id === s.liabilityId)?.name;
    switch (s.kind) {
      case "INCOME": return acc(s.accountTo) && `vào ${acc(s.accountTo)}`;
      case "FUND": return [acc(s.accountFrom) && `từ ${acc(s.accountFrom)}`, fund && `→ quỹ ${fund}`].filter(Boolean).join(" ");
      case "DEBT": return [fund ? `từ quỹ ${fund}` : acc(s.accountFrom) && `từ ${acc(s.accountFrom)}`, debt && `→ ${debt}`].filter(Boolean).join(" ");
      default: return acc(s.accountFrom) && `từ ${acc(s.accountFrom)}`;
    }
  };

  return (
    <div className="min-h-screen bg-slate-50">
      {/* HEADER */}
      <header className="bg-white border-b sticky top-0 z-10 safe-area-inset-top">
        <div className="max-w-screen-2xl mx-auto px-4 sm:px-6 py-3 flex items-center justify-between">
          <div className="flex items-center gap-2 sm:gap-4">
            <button onClick={prevMonth} className="p-2 rounded-lg hover:bg-slate-100 active:bg-slate-200 text-slate-500 touch-target">◀</button>
            <h1 className="text-base sm:text-lg font-bold text-slate-800 whitespace-nowrap">{monthNames[monthIndex]}, {year}</h1>
            <button onClick={nextMonth} className="p-2 rounded-lg hover:bg-slate-100 active:bg-slate-200 text-slate-500 touch-target">▶</button>
            {/* Trạng thái chốt sổ của tháng: bấm để xem / chốt / mở lại */}
            <button
              type="button"
              onClick={() => setClosingOpen(true)}
              title="Chốt số dư tháng"
              className={`text-xs font-medium px-2 py-1 rounded-full whitespace-nowrap ${periodStatus === "CLOSED"
                ? "bg-slate-800 text-white hover:bg-slate-700"
                : "bg-emerald-100 text-emerald-700 hover:bg-emerald-200"}`}
            >
              🔒<span className="hidden sm:inline"> {periodStatus === "CLOSED" ? "Đã chốt" : "Đang mở"}</span>
            </button>
          </div>


          <div className="flex items-center gap-1 sm:gap-2">
            {/* Chuông: thông báo việc cần làm */}
            <NotificationBell notifications={notifications} />
            <button
              onClick={logout}
              className="p-2 rounded-lg hover:bg-rose-100 text-rose-500"
              title="Đăng xuất"
            >
              🚪<span className="hidden sm:inline">Exit</span>
            </button>
          </div>
        </div>

        {/* Tổng tháng: một hàng thẻ cho mọi độ rộng màn hình */}
        <div className="border-t bg-slate-50/50 px-3 sm:px-6 py-1.5">
          <div className="max-w-screen-2xl mx-auto grid grid-cols-4 gap-1 sm:gap-2">
            <SummaryCard label="Thu" value={computedIncome} tone="emerald" />
            <SummaryCard label="Chi" value={computedExpense} tone="rose"
              extra={creditPurchases > 0 && (
                <button type="button" onClick={() => setCreditOpen((v) => !v)}
                  title="Mua trả sau trong tháng: chưa tính vào chi, sẽ tính khi trả nợ"
                  className="text-[10px] sm:text-[11px] text-amber-700 hover:underline leading-tight whitespace-nowrap">
                  +{formatVND(creditPurchases)} trả sau
                </button>
              )} />
            <SummaryCard label="Chuyển" value={computedTransfer} tone="blue" />
            <SummaryCard label="Còn" value={remainingAfterCredit} tone={remainingAfterCredit < 0 ? "rose-strong" : "emerald-strong"}
              warn={remainingAfterCredit < 0}
              extra={creditPurchases > 0 && (
                <span className="hidden 2xl:inline text-[11px] text-slate-500 leading-tight whitespace-nowrap" title="Còn lại trước khi trừ mua trả sau">
                  (chưa trừ trả sau {computedSpendable === null ? "—" : formatVND(computedSpendable)})
                </span>
              )} />
          </div>
        </div>
        {/* Chi tiết mua trả sau (003): mở từ dòng "+… trả sau"; nằm trong header nên luôn thấy khi đã cuộn */}
        {creditOpen && summary?.creditPurchases > 0 && (
          <div className="relative border-t px-3 sm:px-6 py-2 bg-white">
            <CreditPurchaseSection amount={summary.creditPurchases} count={summary.creditPurchaseCount ?? 0} />
            <button type="button" onClick={() => setCreditOpen(false)} aria-label="Đóng"
              className="absolute top-4 right-5 sm:right-8 text-amber-500 hover:text-amber-800 text-sm">✕</button>
          </div>
        )}
      </header>

      {/* MAIN CONTENT */}
      <div className="max-w-screen-2xl mx-auto p-4 sm:p-6 space-y-4 sm:space-y-6">

        {isLocked && (
          <div className="rounded-xl border border-slate-300 bg-slate-100 px-4 py-3 text-sm text-slate-700">
            🔒 {LOCKED_HINT}
          </div>
        )}

        {/* Account Balance - Single row */}
        <AccountBalanceSection
          cashAccounts={cashAccounts}
          salaryAccounts={salaryAccounts}
          savingsAccounts={savingsAccounts}
          advanceAccounts={advanceAccounts}
        />


        {/* Điều chỉnh kỳ trước (US4) - tách riêng khỏi thu/chi phát sinh */}
        <PriorPeriodAdjustmentSection
          adjustmentNet={summary?.adjustmentNet ?? 0}
          adjustments={adjustments}
          adjustmentTransactions={adjustmentTransactions}
          onShowHistory={setHistoryTarget}
          onUndo={setUndoTarget}
        />

        {/* Trong đó lãi vay (004) - một phần của tổng chi, không cộng thêm 
        <LoanInterestLine amount={summary?.loanInterest ?? 0} />*/}

        {/* Income Section */}
        <IncomeSection
          recurringIncomes={recurringIncomes}
          manualIncomes={manualIncomes}
          totalRecurringIncome={totalRecurringIncome}
          totalManualIncome={totalManualIncome}
          onAdd={() => addHandler(TX_INTENT.INCOME)}
          onEdit={(item) => editHandler(TX_INTENT.INCOME, item)}
          onDelete={(item) => deleteHandler(TX_INTENT.INCOME, item)}
          getAccountInfo={getAccountInfo}
          pendingSuggestions={monthSuggestions.filter((s) => s.kind === "INCOME")}
          onAcceptSuggestion={acceptSuggestion}
          onEditSuggestion={setAcceptTarget}
          describeTarget={describeTarget}
          isSuggestionBusy={isSuggestionBusy}
        />

        {/* Salary Allocation Section */}
        <SalaryAllocationSection
          salaryAllocations={salaryAllocations}
          manualSalaryContributions={manualSalaryContributions}
          totalSalaryContributed={totalSalaryContributed}
          onContribute={handleOpenSalaryContribute}
          onDelete={(item) => deleteHandler(TX_INTENT.CONTRIBUTE_SALARY, item)}
          getAccountInfo={getAccountInfo}
        />

        {/* Advance Section */}
        <AdvanceSection
          advanceAccounts={advanceAccounts}
          manualAdvanceRepays={manualAdvanceRepays}
          totalManualAdvanceRepay={totalManualAdvanceRepay}
          onRepay={(account) => openRepay(account)}
          onViewDetails={handleViewAdvanceDetails}
          onDelete={(item) => deleteHandler("ADVANCE_REPAY", item)}
          getAccountInfo={getAccountInfo}
          repaymentsByTx={advanceRepayments}
        />

        {/* Fixed & Manual Expense Grid */}
        <div className="grid lg:grid-cols-2 gap-4 sm:gap-6">
          <FixedExpenseSection
            recurringExpenses={recurringExpenses}
            recurringFundAllocations={recurringFundAllocations}
            recurringDebtPayments={recurringDebtPayments}
            totalRecurringExpense={totalRecurringExpense}
            totalRecurringFund={totalRecurringFund}
            totalRecurringDebt={totalRecurringDebt}
            onAdd={(intent) => addHandler(intent)}
            onEdit={(intent, item) => editHandler(intent, item)}
            onDelete={(intent, item) => deleteHandler(intent, item)}
            getAccountInfo={getAccountInfo}
            pendingSuggestions={monthSuggestions.filter((s) => s.kind !== "INCOME")}
            onAcceptSuggestion={acceptSuggestion}
            onEditSuggestion={setAcceptTarget}
            describeTarget={describeTarget}
            isSuggestionBusy={isSuggestionBusy}
          />

          <ManualExpenseSection
            manualExpenses={manualExpenses}
            manualFundAllocations={manualFundAllocations}
            manualDebtPayments={manualDebtPayments}
            manualSavingsTransfers={manualSavingsTransfers}
            totalManualExpense={totalManualExpense}
            totalManualFund={totalManualFund}
            totalManualDebt={totalManualDebt}
            totalManualSavings={totalManualSavings}
            onAdd={(intent) => addHandler(intent)}
            onEdit={(intent, item) => editHandler(intent, item)}
            onDelete={(intent, item) => deleteHandler(intent, item)}
            getAccountInfo={getAccountInfo}
          />
        </div>

        {/* Giao dịch đã hủy: xem lại lịch sử (FR-005) */}
        <VoidedTransactionsSection month={currentMonth} familyId={familyId} onShowHistory={setHistoryTarget} />
      </div>

      {/* 011: hoàn trả tạm ứng theo từng khoản */}
      <AdvanceRepayModal
        open={!!repayAdvance}
        account={repayAdvance?.account}
        preselect={repayAdvance?.preselect}
        cashAccounts={cashAccounts}
        onClose={() => setRepayAdvance(null)}
        onDone={handleRepayDone}
      />

      {/* Transaction Modal */}
      <AddTransactionModalV2
        open={openTransactionModal}
        onClose={handleCloseModal}
        onSubmit={async (data) => { await addTransaction(data); }}
        cashAccounts={cashAccounts}
        savingsAccounts={savingsAccounts}
        salaryAccounts={salaryAccounts}
        funds={funds}
        liabilities={liabilities}
        defaultDate={today}
        defaultIntent={defaultIntent}
        editingTransaction={editingTransaction}
        salaryContributeData={salaryContributeData}
        onShowHistory={setHistoryTarget}
      />

      {/* Lịch sử bút toán của giao dịch (đang sửa, đã hủy, điều chỉnh) */}
      <TransactionHistoryModal
        transaction={historyTarget}
        onClose={() => setHistoryTarget(null)}
      />

      {/* Điều chỉnh giao dịch của tháng đã chốt */}
      <AdjustTransactionModal
        target={adjustTarget}
        onClose={() => setAdjustTarget(null)}
        onDone={reloadAll}
      />

      {/* 012: hoàn tác một điều chỉnh kỳ trước */}
      <UndoAdjustmentModal
        adjustment={undoTarget}
        onClose={() => setUndoTarget(null)}
        onDone={reloadAll}
      />

      {/* Popup chi tiết: gợi ý thu chi cố định (mở từ chuông) */}
      <Modal
        open={suggestionsOpen}
        title="🔁 Thu chi cố định chờ xác nhận"
        subtitle="✓ để đồng ý · bấm vào dòng để sửa rồi đồng ý · Bỏ qua để bỏ tháng này"
        onClose={() => setSuggestionsOpen(false)}
      >
        <RecurringSuggestionsPanel suggestions={suggestions} onEdit={setAcceptTarget} describeTarget={describeTarget} />
      </Modal>

      {/* Chốt số dư tháng (002 US3) */}
      <SidePanel open={closingOpen} title={`🔒 Chốt số dư ${monthNames[monthIndex].toLowerCase()}, ${year}`}
        onClose={() => setClosingOpen(false)} width="sm:max-w-2xl">
        <MonthClosingPanel month={currentMonth} periodStatus={periodStatus} onChanged={reloadAll} embedded />
      </SidePanel>

      {/* Sửa rồi đồng ý gợi ý cố định (005 FR-013) */}
      {acceptTarget && (
        <SuggestionAcceptModal
          suggestion={acceptTarget}
          currentMonth={suggestions.currentMonth}
          accounts={[...cashAccounts, ...salaryAccounts, ...savingsAccounts, ...advanceAccounts]
            .filter((a, i, all) => all.findIndex((b) => b.id === a.id) === i)}
          funds={funds}
          onClose={() => setAcceptTarget(null)}
          onAccept={(overrides) => suggestions.accept(acceptTarget, overrides)}
        />
      )}

      {/* Delete Confirmation Modal */}
      <ConfirmDeleteModal
        open={!!deleteTarget}
        title="Xoá giao dịch"
        description={`Xoá "${deleteTarget?.note || deleteTarget?.name}" ?`}
        onCancel={() => setDeleteTarget(null)}
        onConfirm={async () => {
          await runSafely(() => deleteTransaction(deleteTarget.id, deleteTarget._intent, deleteTarget.version));
          setDeleteTarget(null);
        }}
      />

      {/* 011: chi tiết tạm ứng — trạng thái từng khoản, lịch sử hoàn, hoàn nhanh một khoản */}
      <AdvanceDetailModal
        open={showAdvanceDetail}
        onClose={handleCloseAdvanceDetail}
        account={selectedAdvanceAccount}
        reloadKey={summary}
        onRepayItem={(item) => openRepay(selectedAdvanceAccount, [{ itemType: item.itemType, itemId: item.itemId }])}
      />
    </div>
  );
}

const CARD_TONE = {
  emerald: { box: "bg-emerald-50", label: "text-emerald-600", value: "text-emerald-700 font-semibold" },
  rose: { box: "bg-rose-50", label: "text-rose-600", value: "text-rose-700 font-semibold" },
  blue: { box: "bg-blue-50", label: "text-blue-600", value: "text-blue-700 font-semibold" },
  "emerald-strong": { box: "bg-emerald-100", label: "text-emerald-600", value: "text-emerald-700 font-bold" },
  "rose-strong": { box: "bg-rose-100", label: "text-rose-600", value: "text-rose-700 font-bold" },
};

/** Một ô trong hàng tổng tháng (Thu / Chi / Chuyển / Còn). */
function SummaryCard({ label, value, tone, extra, warn }) {
  const t = CARD_TONE[tone];
  return (
    <div className={`min-w-0 flex flex-col sm:flex-row sm:flex-wrap items-center justify-center text-center gap-x-1.5 px-1 py-0.5 sm:py-1 rounded-lg ${t.box}`}>
      <span className={`text-[10px] sm:text-xs ${t.label}`}>{label}</span>
      <span className={`text-xs sm:text-sm tabular-nums truncate max-w-full ${t.value}`}>
        {value === null || value === undefined ? "—" : formatVND(value)}{warn && " ⚠️"}
      </span>
      {extra}
    </div>
  );
}
