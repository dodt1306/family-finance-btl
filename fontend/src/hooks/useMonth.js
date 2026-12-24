import { useEffect, useMemo, useState, useRef } from "react";
import { monthApi, accountApi, transactionApi, fundApi, liabilityApi, loanApi } from "@/api/api";
import { useToast } from "@/contexts/ToastContext";
import { notifyFundWarnings } from "@/utils/apiErrors";

/**
 * useMonth
 * - SINGLE SOURCE OF TRUTH cho nghiệp vụ THÁNG
 * - KHÔNG trả undefined cho component
 */
export function useMonth({ month, familyId }) {
  // 007 FR-035a: cảnh báo khi khoản chi gắn quỹ làm quỹ âm.
  const toast = useToast();
  /* ======================
     STATE
  ====================== */
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [cashAccounts, setCashAccounts] = useState([]);
  const [savingsAccounts, setSavingsAccounts] = useState([]);
  const [advanceAccounts, setAdvanceAccounts] = useState([]);
  const [salaryAccounts, setSalaryAccounts] = useState([]); // ⬅️ THÊM MỚI
  const [funds, setFunds] = useState([]);
  const [liabilities, setLiabilities] = useState([]);
  // 012: điều chỉnh kỳ trước đang hiệu lực của tháng (kể cả điều chỉnh chỉ hủy), để xem và hoàn tác.
  const [adjustments, setAdjustments] = useState([]);
  const isInitialLoad = useRef(true);

  /* ======================
     FETCHERS
  ====================== */
  const fetchMonth = async (showLoading = true) => {
    // Chỉ show loading ở lần load đầu tiên
    if (showLoading && isInitialLoad.current) {
      setLoading(true);
    }
    try {
      const [res, adj] = await Promise.all([
        monthApi.getDetail(month, familyId),
        // 012: lỗi tải danh sách điều chỉnh không được làm hỏng cả trang tháng.
        transactionApi.adjustments(month).catch(() => []),
      ]);
      setData(res);
      setAdjustments(Array.isArray(adj) ? adj : []);
    } finally {
      if (isInitialLoad.current) {
        setLoading(false);
        isInitialLoad.current = false;
      }
    }
  };

  const fetchCashAccounts = async () => {
    const accounts = await accountApi.list(familyId);
    const list = Array.isArray(accounts) ? accounts : [];
    const cashAndAdvance = list.filter(a => a.type === "CASH" || a.type === "ADVANCE" || a.type === "SALARY");
    // Ưu tiên CASH lên đầu
    cashAndAdvance.sort((a, b) => (a.type === "CASH" ? -1 : 1) - (b.type === "CASH" ? -1 : 1));
    setCashAccounts(cashAndAdvance);
    setSavingsAccounts(list.filter(a => a.type === "SAVINGS"));
    setAdvanceAccounts(list.filter(a => a.type === "ADVANCE"));
    setSalaryAccounts(list.filter(a => a.type === "SALARY")); // ⬅️ THÊM MỚI
  };

  const fetchFunds = async () => {
    const data = await fundApi.list(familyId);
    const list = Array.isArray(data) ? data : [];
    setFunds(list);
  };

  const fetchLiabilities = async () => {
    const data = await liabilityApi.list(familyId);
    const list = Array.isArray(data) ? data : [];
    setLiabilities(list);
  };

  /* ======================
     EFFECT
  ====================== */
  useEffect(() => {
    fetchMonth();
    fetchCashAccounts();
    fetchFunds();
    fetchLiabilities();
  }, [month, familyId]);

  /* ======================
     SAFE RAW DATA
  ====================== */
  const transactions = Array.isArray(data?.transactions)
    ? data.transactions
    : [];

  const summary = data?.summary ?? {
    income: 0,
    expense: 0,
    transfer: 0, // giữ tương thích; nay = allocation
    carryOverFromPrev: 0,
    spendable: 0,
    allocation: 0,
    withdrawal: 0,
    adjustmentNet: 0,
    periodStatus: "OPEN",
    creditPurchases: 0, // mua trả sau phát sinh trong tháng (chỉ xem)
    creditPurchaseCount: 0,
    loanInterest: 0, // 004: "Trong đó lãi vay" (một phần của expense)
  };

  // CLOSED = tháng đã khóa (đã chốt, hoặc sớm hơn tháng chốt gần nhất): chỉ điều chỉnh, không sửa/xóa.
  const periodStatus = summary.periodStatus || data?.status || "OPEN";
  const isLocked = periodStatus === "CLOSED";

  // Giao dịch thay thế sinh từ điều chỉnh kỳ trước (source ADJUSTMENT): hiển thị tách riêng.
  const adjustmentTransactions = useMemo(
    () => transactions.filter(t => t.source === "ADJUSTMENT"),
    [transactions]
  );

  /* ======================
     DERIVED DATA
  ====================== */
  
  // ============ CỐ ĐỊNH (RECURRING) ============
  const recurringIncomes = useMemo(
    () => transactions.filter(t => t.type === "INCOME" && t.source === "RECURRING"),
    [transactions]
  );

  const recurringExpenses = useMemo(
    () => transactions.filter(t => t.type === "EXPENSE" && t.source === "RECURRING"&& !t.liabilityId),
    [transactions]
  );

  const recurringFundAllocations = useMemo(
    () => transactions.filter(t => t.type === "TRANSFER" && t.fundId && t.source === "RECURRING"),
    [transactions]
  );

  const recurringDebtPayments = useMemo(
    () => transactions.filter(t => t.liabilityId && t.source === "RECURRING"),
    [transactions]
  );

  // ============ PHÁT SINH (MANUAL) ============
  const manualIncomes = useMemo(
    () => transactions.filter(t => t.type === "INCOME" && t.source === "MANUAL"),
    [transactions]
  );

  const manualExpenses = useMemo(
    () => transactions.filter(t => t.type === "EXPENSE" && t.source === "MANUAL" && !t.liabilityId),
    [transactions]
  );

  const manualFundAllocations = useMemo(
    () => transactions.filter(t => t.type === "TRANSFER" && t.fundId && t.source === "MANUAL"),
    [transactions]
  );

  const manualDebtPayments = useMemo(
    () => transactions.filter(t => t.liabilityId && t.source === "MANUAL"),
    [transactions]
  );

  // Giao dịch công nợ nội bộ: đến tài khoản ADVANCE
  const manualAdvanceRepays = useMemo(
    () => transactions.filter(t => {
      const advAcc = advanceAccounts.find(a => a.id === t.toAccount);
      return advAcc && t.source === "MANUAL";
    }),
    [transactions, advanceAccounts]
  );
  const totalManualAdvanceRepay = useMemo(
    () => manualAdvanceRepays.reduce((s, t) => s + t.amount, 0),
    [manualAdvanceRepays]
  );

  // ============ SALARY ALLOCATIONS ============
  // Đặt salaryAccountIds TRƯỚC manualSavingsTransfers để dùng filter
  const salaryAccountIds = useMemo(
    () => salaryAccounts.map(a => a.id),
    [salaryAccounts]
  );

  // Tiết kiệm - loại trừ chuyển từ SALARY (nộp lương về quỹ) và loại trừ chuyển đến tài khoản có type = ADVANCE
  const manualSavingsTransfers = useMemo(
    () => transactions.filter(t => 
      t.type === "TRANSFER" && 
      !t.fundId && 
      !t.liabilityId && 
      t.source === "MANUAL" &&
      !salaryAccountIds.includes(t.fromAccount) && // ⬅️ Loại trừ SALARY → CASH
      !cashAccounts.find(a => a.id === t.toAccount && a.type === "ADVANCE") // ⬅️ Loại trừ tài khoản có type = ADVANCE
    ),
    [transactions, salaryAccountIds, cashAccounts]
  );

  const cashOnlyAccountIds = useMemo(
    () => cashAccounts.filter(a => a.type === "CASH").map(a => a.id),
    [cashAccounts]
  );

  // Thu nhập vào SALARY (nhận lương)
  const salaryIncomes = useMemo(
    () => transactions.filter(t => 
      t.type === "INCOME" && salaryAccountIds.includes(t.toAccount)
    ),
    [transactions, salaryAccountIds]
  );

  // Chi từ SALARY (gửi xe, trả nợ trực tiếp từ lương...)
  const salaryExpenses = useMemo(
    () => transactions.filter(t => 
      (t.type === "EXPENSE" || t.liabilityId) && 
      salaryAccountIds.includes(t.fromAccount)
    ),
    [transactions, salaryAccountIds]
  );

  // Transfer từ SALARY → CASH (nộp quỹ chung)
  const salaryTransfers = useMemo(
    () => transactions.filter(t => 
      t.type === "TRANSFER" && 
      !t.fundId &&
      salaryAccountIds.includes(t.fromAccount) &&
      cashOnlyAccountIds.includes(t.toAccount)
    ),
    [transactions, salaryAccountIds, cashOnlyAccountIds]
  );

  // Tính toán phân bổ cho từng SALARY account
  const salaryAllocations = useMemo(() => {
    return salaryAccounts.map(salary => {
      const incomes = salaryIncomes.filter(t => t.toAccount === salary.id);
      const expenses = salaryExpenses.filter(t => t.fromAccount === salary.id);
      const transfers = salaryTransfers.filter(t => t.fromAccount === salary.id);

      const totalIncome = incomes.reduce((s, t) => s + t.amount, 0);
      const totalExpense = expenses.reduce((s, t) => s + t.amount, 0);
      const totalTransferred = transfers.reduce((s, t) => s + t.amount, 0);
      const remaining = totalIncome - totalExpense;
      const unallocated = remaining - totalTransferred;

      return {
        account: salary,
        incomes,
        expenses,
        transfers,
        totalIncome,
        totalExpense,
        totalTransferred,
        remaining,
        unallocated,
      };
    });
  }, [salaryAccounts, salaryIncomes, salaryExpenses, salaryTransfers]);

  const totalSalaryContributed = useMemo(
    () => salaryAllocations.reduce((s, a) => s + a.totalTransferred, 0),
    [salaryAllocations]
  );

  const totalSalaryIncome = useMemo(
    () => salaryIncomes.reduce((s, t) => s + t.amount, 0),
    [salaryIncomes]
  );

  const totalSalaryExpense = useMemo(
    () => salaryExpenses.reduce((s, t) => s + t.amount, 0),
    [salaryExpenses]
  );

  // ============ LEGACY (để tương thích) ============
  const incomes = useMemo(
    () => transactions.filter(t => t.type === "INCOME"),
    [transactions]
  );

  const fixedExpenses = useMemo(
    () => transactions.filter(t => t.source === "RECURRING"),
    [transactions]
  );

  const manualByDate = useMemo(() => {
    return transactions
      .filter(t => t.source === "MANUAL")
      .reduce((acc, t) => {
        const date = t.date || "unknown";
        acc[date] = acc[date] || [];
        acc[date].push(t);
        return acc;
      }, {});
  }, [transactions]);

  const isOverSpend = summary.spendable < 0;

  /* ======================
     COMMANDS
  ====================== */
 const addTransaction = async (payload) => {

    const {
      id,
      requestId,
      expectedVersion,
      intent,
      type,
      date,
      amount,
      note,
      ownerType,
      accountFrom,
      accountTo,
      fundId,
      liabilityId,
    } = payload;

    // PAY_DEBT khoản vay có lịch (004): tách gốc / lãi, tháng hạch toán = tháng của ngày trả.
    if (intent === "PAY_DEBT" && payload.loan && !id) {
      await loanApi.pay(liabilityId, {
        ...(requestId && { requestId }),
        installmentNo: payload.loan.installmentNo,
        principal: payload.loan.principal,
        interest: payload.loan.interest,
        date,
        closingMonth: payload.loan.closingMonth || date?.slice(0, 7) || month,
        ownerType,
        ...(note && { note }),
        ...(accountFrom && { accountFrom }),
        ...(fundId && { fundId }),
      });
    } else if (intent === "PAY_DEBT") {
      const paymentPayload = {
        ...(id && { transactionId: id }),
        // Chống ghi trùng khi bấm hai lần / mạng chập chờn; phát hiện sửa đồng thời khi sửa.
        ...(requestId && { requestId }),
        ...(id && expectedVersion != null && { expectedVersion }),
        familyId,
        type,
        amount,
        date,
        closingMonth: month,
        note,
        ownerType,
        // DIRECT (EXPENSE): có accountFrom
        // FROM_FUND (TRANSFER): có fundId
        ...(accountFrom && { accountFrom }),
        ...(fundId && { fundId }),
      };

      if (id) {
        // Editing existing payment
        notifyFundWarnings(await liabilityApi.updatePayment(liabilityId, paymentPayload), toast);
      } else {
        // Creating new payment
        notifyFundWarnings(await liabilityApi.pay(liabilityId, paymentPayload), toast);
      }

    } else {
      // 011: hoàn trả tạm ứng không đi qua đây nữa — AdvanceRepayModal gọi advanceApi.repay (POST /api/advances/…/repay).
      // Build transaction payload based on intent
      const txPayload = {
        ...(id && { id }),
        ...(requestId && { requestId }),
        ...(expectedVersion != null && { expectedVersion }),
        familyId,
        date,
        type,
        amount,
        ownerType,
        closingMonth: month,
        note,
        source: "MANUAL",
      };

      // Add account fields based on intent
      if (intent === "INCOME") {
        txPayload.accountTo = accountTo;
      } else if (intent === "EXPENSE") {
        txPayload.accountFrom = accountFrom;
      } else if (intent === "SAVE_MONEY") {
        txPayload.accountFrom = accountFrom;
        txPayload.accountTo = accountTo;
      } else if (intent === "ALLOCATE_FUND") {
        txPayload.accountFrom = accountFrom;
        txPayload.fundId = fundId;
      } else if (intent === "CONTRIBUTE_SALARY") {
        // Nộp lương về quỹ chung
        txPayload.accountFrom = accountFrom;
        txPayload.accountTo = accountTo;
      }

      notifyFundWarnings(await transactionApi.save(txPayload), toast);
    }

    await fetchMonth(false);
    await fetchCashAccounts();
    await fetchFunds();
    await fetchLiabilities();
  };


  // version: phiên bản giao dịch đang hiển thị; bị người khác sửa trước thì backend trả TX_VERSION_CONFLICT.
  const deleteTransaction = async (transactionId, intent, version) => {
    if (intent === "PAY_DEBT") {
      // PAY_DEBT: dùng API riêng
      await liabilityApi.deletePayment(transactionId, version);
    } else {
      await transactionApi.delete(transactionId, version);
    }
    // Refetch nhưng KHÔNG show loading
    await reloadAll();
  };

  // Tải lại tháng + số dư sau các thao tác ngoài form (chốt, mở lại, điều chỉnh).
  const reloadAll = async () => {
    await fetchMonth(false);
    await fetchCashAccounts();
    await fetchFunds();
    await fetchLiabilities();
  };

  /* ======================
     RETURN CONTRACT
  ====================== */
  return {
    /* state */
    loading,

    /* raw / summary */
    summary,
    isOverSpend,
    periodStatus,
    isLocked,
    adjustmentTransactions,
    adjustments,

    /* cố định (RECURRING) */
    recurringIncomes,
    recurringExpenses,
    recurringFundAllocations,
    recurringDebtPayments,

    /* phát sinh (MANUAL) */
    manualIncomes,
    manualExpenses,
    manualFundAllocations,
    manualDebtPayments,
    manualSavingsTransfers,
    manualSalaryContributions: salaryTransfers, // Nộp lương về quỹ chung
    manualAdvanceRepays,
    totalManualAdvanceRepay,

    /* legacy */
    incomes,
    fixedExpenses,
    manualByDate,

    /* accounts */
    cashAccounts,
    savingsAccounts,
    advanceAccounts,
    salaryAccounts,

    /* salary allocations */
    salaryAllocations,
    totalSalaryContributed,
    totalSalaryIncome,
    totalSalaryExpense,

    /* funds */
    funds,

    /* liabilities */
    liabilities,

    /* commands */
    addTransaction,
    deleteTransaction,
    refresh: fetchMonth,
    reloadAll,
  };
}
