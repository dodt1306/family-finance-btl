import { useCallback, useEffect, useMemo, useState } from "react";
import { AlertTriangle, CalendarCheck, HandCoins, Landmark, Percent, Plus } from "lucide-react";
import { useAuth } from "@/contexts/AuthContext";
import { useToast } from "@/contexts/ToastContext";
import { accountApi, fundApi, liabilityApi, loanApi } from "@/api/api";
import { describeApiError, notifyFundWarnings } from "@/utils/apiErrors";
import { matchesQuery } from "@/utils/text";
import { CREDITOR_LABEL, fmtDate, statusLabel } from "@/utils/loan";
import {
  ActionMenu, EmptyState, ErrorState, FilterSelect, Money, PageHeader, ProgressBar, SkeletonList, StatCard,
  StatusBadge, Toolbar,
} from "@/components/manage";
import LoanFormModal from "@/components/LoanFormModal";
import LoanDetailPanel from "@/components/LoanDetailPanel";
import LoanPaymentModal from "@/components/LoanPaymentModal";
import LiabilityHistoryModal from "@/components/LiabilityHistoryModal";
import AddTransactionModalV2 from "@/components/AddTransactionModalV2";
import UpcomingList from "@/components/loans/UpcomingList";
import DebtFormModal from "@/components/loans/DebtFormModal";
import LiabilityEditModal from "@/components/loans/LiabilityEditModal";

const SORTS = [
  { value: "remaining", label: "Dư nợ lớn trước" },
  { value: "nextDue", label: "Kỳ tới sớm trước" },
  { value: "rate", label: "Lãi suất cao trước" },
];

/**
 * Trang "Khoản vay" (spec 007 US3, thay "Quản lý nợ" của 004). Giữ mọi chức năng 004 (khai báo khoản vay có
 * lịch, chi tiết & lịch trả, trả kỳ, trả trước, đổi lãi suất, đối chiếu, trả nợ không lịch, lịch sử) và thêm
 * thẻ tổng quan, khu "Sắp đến hạn", tiến độ, lọc / sắp xếp, thêm khoản nợ khác, sửa thông tin chung.
 */
export default function LoansPage({ openLiabilityId } = {}) {
  const { user } = useAuth();
  const toast = useToast();
  const familyId = user?.familyId;
  const [overview, setOverview] = useState(null);
  const [liabilities, setLiabilities] = useState([]);
  const [accounts, setAccounts] = useState([]);
  const [funds, setFunds] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const [query, setQuery] = useState("");
  const [creditor, setCreditor] = useState("");
  const [status, setStatus] = useState("OPEN");
  const [sort, setSort] = useState("remaining");

  const [form, setForm] = useState(null);        // LoanFormModal { mode, liability }
  const [debtForm, setDebtForm] = useState(false);
  const [edit, setEdit] = useState(null);
  const [detailId, setDetailId] = useState(null);
  const [payLoan, setPayLoan] = useState(null);
  const [payDebt, setPayDebt] = useState(null);
  const [history, setHistory] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [o, ls, accs, fs] = await Promise.all([
        loanApi.overview(),
        liabilityApi.list(familyId),
        accountApi.list(familyId),
        fundApi.list(familyId).catch(() => []),
      ]);
      setOverview(o);
      setLiabilities(Array.isArray(ls) ? ls : []);
      const cash = (Array.isArray(accs) ? accs : []).filter((a) => ["CASH", "ADVANCE", "SALARY", "BANK"].includes(a.type));
      cash.sort((a, b) => (a.type === "CASH" ? -1 : 1) - (b.type === "CASH" ? -1 : 1));
      setAccounts(cash);
      setFunds(Array.isArray(fs) ? fs : []);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [familyId]);

  useEffect(() => { load(); }, [load]);

  // 008 FR-009: mở từ trang Biểu đồ thì mở luôn chi tiết khoản vay.
  useEffect(() => { if (openLiabilityId) setDetailId(openLiabilityId); }, [openLiabilityId]);

  const items = useMemo(() => overview?.items || [], [overview]);
  const liabilityById = useMemo(() => Object.fromEntries(liabilities.map((l) => [l.id, l])), [liabilities]);
  const itemById = useMemo(() => Object.fromEntries(items.map((i) => [i.liabilityId, i])), [items]);

  const visible = useMemo(() => {
    const list = items.filter((it) => {
      if (creditor && it.creditorType !== creditor) return false;
      if (status === "OPEN" && it.displayStatus === "PAID_OFF") return false;
      if (status !== "OPEN" && status !== "ALL" && it.displayStatus !== status) return false;
      return matchesQuery(query, it.name, it.contractNo, it.lender, it.note);
    });
    const key = {
      remaining: (i) => -i.remaining,
      nextDue: (i) => (i.nextDueDate || i.dueDate ? new Date(i.nextDueDate || i.dueDate).getTime() : Number.MAX_SAFE_INTEGER),
      rate: (i) => -(Number(i.currentRate) || 0),
    }[sort];
    return [...list].sort((a, b) => key(a) - key(b));
  }, [items, creditor, status, query, sort]);

  // Trả nợ khoản không có lịch: giữ luồng cũ (POST /api/liabilities/{id}/pay, 003).
  const payOldWay = async (payload) => {
    const res = await liabilityApi.pay(payload.liabilityId, {
      requestId: payload.requestId,
      familyId,
      type: payload.type,
      amount: payload.amount,
      date: payload.date,
      closingMonth: payload.date?.slice(0, 7),
      note: payload.note,
      ownerType: payload.ownerType,
      ...(payload.accountFrom && { accountFrom: payload.accountFrom }),
      ...(payload.fundId && { fundId: payload.fundId }),
    });
    notifyFundWarnings(res, toast);
    toast.success("Đã ghi khoản trả nợ");
    await load();
  };

  const startPay = (liabilityId) => {
    const it = itemById[liabilityId];
    if (!it) return;
    if (it.hasLoanTerms) setPayLoan(it);
    else setPayDebt(liabilityById[liabilityId]);
  };

  const monthLabel = overview?.month ? overview.month.split("-").reverse().join("/") : "";
  const dueRemaining = overview?.totalDueThisMonth ?? 0;

  return (
    <div className="mx-auto max-w-7xl space-y-5 px-4 py-6 sm:px-6">
      <PageHeader
        title="Khoản vay"
        description="Dư nợ, kỳ trả sắp tới và lịch sử trả nợ của mọi khoản vay."
        actions={(
          <>
            <button type="button" onClick={() => setDebtForm(true)} className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white hover:bg-slate-50">
              <HandCoins className="h-4 w-4" aria-hidden="true" /> Thêm khoản nợ khác
            </button>
            <button type="button" onClick={() => setForm({ mode: "create" })} className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
              <Plus className="h-4 w-4" aria-hidden="true" /> Khoản vay ngân hàng
            </button>
          </>
        )}
      />

      {error && <ErrorState message={error} onRetry={load} />}
      {loading && !overview && <SkeletonList cards={4} rows={4} />}

      {overview && (
        <>
          <div className="grid grid-cols-2 gap-2 sm:gap-3 lg:grid-cols-4">
            <StatCard label="Tổng dư nợ" value={<Money value={overview.totalRemaining} />} icon={Landmark} tone="danger" />
            <StatCard label={`Còn phải trả tháng ${monthLabel}`} value={<Money value={dueRemaining} />} icon={CalendarCheck}
              tone="brand" info={`Đã trả trong tháng ${new Intl.NumberFormat("vi-VN").format(overview.paidThisMonth ?? 0)} đ`} />
            <StatCard label="Tổng lãi đã trả" value={<Money value={overview.interestPaidTotal ?? 0} />} icon={Percent} tone="neutral" />
            <StatCard label="Kỳ quá hạn" value={overview.overdueCount ?? 0} icon={AlertTriangle}
              tone={overview.overdueCount > 0 ? "danger" : "positive"} info={overview.overdueCount > 0 ? "Cần trả ngay" : "Không có kỳ quá hạn"} />
          </div>

          <UpcomingList items={overview.upcoming} onPay={(u) => startPay(u.liabilityId)} />

          <Toolbar query={query} onQuery={setQuery} placeholder="Tìm khoản vay, số hợp đồng…"
            sort={sort} onSort={setSort} sortOptions={SORTS}>
            <FilterSelect label="Chủ nợ" value={creditor} onChange={setCreditor}
              options={[{ value: "", label: "Tất cả" }, ...Object.entries(CREDITOR_LABEL).map(([value, label]) => ({ value, label }))]} />
            <FilterSelect label="Trạng thái" value={status} onChange={setStatus}
              options={[
                { value: "OPEN", label: "Còn nợ" },
                { value: "OVERDUE", label: "Quá hạn" },
                { value: "PAID_OFF", label: "Đã tất toán" },
                { value: "ALL", label: "Tất cả" },
              ]} />
          </Toolbar>

          {visible.length === 0 ? (
            <EmptyState icon={Landmark}
              title={items.length === 0 ? "Chưa có khoản nợ nào" : "Không có khoản nợ phù hợp"}
              description={items.length === 0 ? "Khai báo khoản vay ngân hàng để có lịch trả và số gợi ý mỗi tháng." : "Thử đổi bộ lọc."}
              action={items.length === 0 && (
                <button type="button" onClick={() => setForm({ mode: "create" })} className="btn btn-sm btn-primary">Thêm khoản vay</button>
              )} />
          ) : (
            <div className="grid gap-3 lg:grid-cols-2">
              {visible.map((it) => (
                <LoanCard key={it.liabilityId} it={it}
                  onPay={() => startPay(it.liabilityId)}
                  onOpen={() => (it.hasLoanTerms ? setDetailId(it.liabilityId) : setHistory({ id: it.liabilityId, name: it.name }))}
                  menu={[
                    { label: "Trả nợ", hidden: it.displayStatus === "PAID_OFF" || it.remaining <= 0, onClick: () => startPay(it.liabilityId) },
                    { label: it.hasLoanTerms ? "Chi tiết & lịch trả" : "Lịch sử", onClick: () => (it.hasLoanTerms ? setDetailId(it.liabilityId) : setHistory({ id: it.liabilityId, name: it.name })) },
                    { label: "Lịch sử trả nợ", hidden: !it.hasLoanTerms, onClick: () => setHistory({ id: it.liabilityId, name: it.name }) },
                    { label: "Sửa thông tin", onClick: () => setEdit(it) },
                    {
                      label: "Bổ sung thông tin khoản vay", hidden: it.hasLoanTerms || it.displayStatus === "PAID_OFF",
                      onClick: () => setForm({ mode: "attach", liability: { id: it.liabilityId, name: it.name, remainingAmount: it.remaining } }),
                    },
                  ]} />
              ))}
            </div>
          )}
        </>
      )}

      {form && (
        <LoanFormModal mode={form.mode} liability={form.liability} onClose={() => setForm(null)}
          onSaved={(d) => { load(); if (d?.liabilityId) setDetailId(d.liabilityId); }} />
      )}
      {debtForm && <DebtFormModal onClose={() => setDebtForm(false)} onSaved={load} />}
      {edit && <LiabilityEditModal item={edit} onClose={() => setEdit(null)} onSaved={load} />}
      {detailId && <LoanDetailPanel liabilityId={detailId} accounts={accounts} onClose={() => setDetailId(null)} onChanged={load} />}
      {payLoan && <LoanPaymentModal loan={payLoan} accounts={accounts} onClose={() => setPayLoan(null)} onPaid={load} />}
      {payDebt && (
        <AddTransactionModalV2 open={!!payDebt} onClose={() => setPayDebt(null)} onSubmit={payOldWay}
          cashAccounts={accounts} funds={funds} liabilities={[payDebt]}
          defaultDate={new Date().toISOString().slice(0, 10)} defaultIntent="PAY_DEBT" />
      )}
      {history && <LiabilityHistoryModal liability={history} onClose={() => setHistory(null)} />}
    </div>
  );
}

/** Thẻ của một khoản vay. */
function LoanCard({ it, onPay, onOpen, menu }) {
  const cur = it.currentInstallment;
  const badge = statusLabel(cur);
  const pastDue = !it.hasLoanTerms && it.displayStatus === "OVERDUE";
  return (
    <article className={`rounded-2xl border bg-white p-4 shadow-sm ${it.displayStatus === "OVERDUE" ? "border-rose-200" : "border-slate-200"}`}>
      <div className="flex items-start gap-2">
        <button type="button" onClick={onOpen} className="min-w-0 flex-1 text-left">
          <div className="flex flex-wrap items-center gap-1.5">
            <h3 className="truncate font-bold text-slate-800">{it.name}</h3>
            <StatusBadge status={pastDue ? "PAST_DUE_DATE" : it.displayStatus}
              text={it.displayStatus === "OVERDUE" && it.overdueDays ? `${pastDue ? "Quá hẹn trả" : "Quá hạn"} ${it.overdueDays} ngày` : undefined} />
          </div>
          <p className="mt-0.5 text-xs text-slate-500">
            {CREDITOR_LABEL[it.creditorType] || it.creditorType}
            {it.lender && <> · {it.lender}</>}
            {it.hasLoanTerms ? <> · HĐ {it.contractNo}</> : <> · không có lịch</>}
          </p>
        </button>
        <ActionMenu items={menu} label={`Thao tác cho ${it.name}`} />
      </div>

      <div className="mt-3 flex items-end justify-between gap-3">
        <div>
          <p className="text-xs text-slate-500">Dư nợ</p>
          <p className="text-xl font-bold text-rose-700"><Money value={it.remaining} /></p>
          {it.principalTotal > 0 && <p className="text-xs text-slate-500">/ gốc <Money value={it.principalTotal} /></p>}
        </div>
        {it.displayStatus !== "PAID_OFF" && it.remaining > 0 && (
          <button type="button" onClick={onPay} className="btn btn-sm btn-primary">Trả nợ</button>
        )}
      </div>

      {it.progressPct != null && (
        <div className="mt-3">
          <ProgressBar value={it.progressPct} tone={it.displayStatus === "PAID_OFF" ? "positive" : "brand"}
            label={<>Đã trả <Money value={it.paidPrincipal} /></>} />
        </div>
      )}

      <dl className="mt-3 grid grid-cols-2 gap-x-3 gap-y-1.5 text-xs sm:grid-cols-3">
        {it.currentRate != null && <Info label="Lãi suất" value={`${Number(it.currentRate).toLocaleString("vi-VN")}%/năm`} />}
        {it.nextDueDate && <Info label="Kỳ tới" value={fmtDate(it.nextDueDate)} />}
        {it.remainingInstallments != null && it.hasLoanTerms && <Info label="Số kỳ còn lại" value={it.remainingInstallments} />}
        {!it.hasLoanTerms && it.dueDate && <Info label="Hẹn trả" value={fmtDate(it.dueDate)} />}
        {it.hasLoanTerms && <Info label="Lãi đã trả" value={<Money value={it.interestPaidTotal} />} />}
      </dl>

      {cur && it.displayStatus !== "PAID_OFF" && (
        <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl bg-slate-50 px-3 py-2 text-xs">
          <span className="text-slate-600">Kỳ {cur.installmentNo} · hạn {fmtDate(cur.dueDate)} · gốc <Money value={cur.principal} /> + lãi <Money value={cur.interest} /></span>
          {badge && <span className={`rounded-full px-2 py-0.5 font-medium ${badge.cls}`}>{badge.text}</span>}
        </div>
      )}
      {it.note && <p className="mt-2 text-xs text-slate-500">{it.note}</p>}
    </article>
  );
}

/** Một dòng thông tin có nhãn. */
function Info({ label, value }) {
  return (
    <div className="min-w-0">
      <dt className="text-slate-500">{label}</dt>
      <dd className="truncate font-medium text-slate-800">{value}</dd>
    </div>
  );
}
