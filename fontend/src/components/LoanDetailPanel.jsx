import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { loanApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { formatVND } from "@/utils/money";
import { defaultInstallmentPrincipal, digits, fmtDate, grouped, statusLabel, todayIso } from "@/utils/loan";
import LiabilityHistoryModal from "@/components/LiabilityHistoryModal";

const TABS = [
  { id: "schedule", label: "Lịch trả" },
  { id: "prepay", label: "Trả trước" },
  { id: "rate", label: "Đổi lãi suất" },
  { id: "principal", label: "Gốc mỗi kỳ" },
  { id: "reconcile", label: "Đối chiếu" },
];

const SETTLED = ["PAID", "PAID_LATE", "PAID_BEFORE_TRACKING"];

/**
 * Chi tiết khoản vay (spec 004 FR-015): điều khoản, dư nợ, lãi cộng dồn, lịch trả từng kỳ; đổi lãi suất,
 * sửa gốc mỗi kỳ, trả trước (2 chế độ), đối chiếu dư nợ ngân hàng; lịch sử.
 */
export default function LoanDetailPanel({ liabilityId, accounts = [], onClose, onChanged }) {
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState("schedule");
  const [showHistory, setShowHistory] = useState(false);

  const load = useCallback(() => {
    if (!liabilityId) return;
    setLoading(true);
    setError(null);
    loanApi
      .schedule(liabilityId)
      .then(setDetail)
      .catch((e) => setError(describeApiError(e)))
      .finally(() => setLoading(false));
  }, [liabilityId]);

  useEffect(() => { load(); }, [load]);

  const changed = (d) => {
    if (d && d.installments) setDetail(d); else load();
    onChanged?.();
  };

  if (!liabilityId) return null;
  const t = detail?.terms;

  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-end sm:items-center justify-center z-50 p-0 sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="bg-white w-full sm:max-w-4xl h-[92vh] rounded-t-2xl sm:rounded-2xl shadow-2xl flex flex-col overflow-hidden">
        <div className="bg-gradient-to-r from-slate-800 to-slate-700 text-white px-5 py-4 flex items-center justify-between gap-3">
          <div className="min-w-0">
            <h2 className="text-lg font-bold truncate">{detail?.name || "Khoản vay"}</h2>
            {t && (
              <p className="text-xs text-white/70 truncate">
                HĐ {t.contractNo}{t.lender ? ` · ${t.lender}` : ""} · vay {formatVND(t.loanAmount)} ngày {fmtDate(t.loanDate)}
                {" "}· đến hạn {fmtDate(t.maturityDate)} · trả ngày {t.paymentDay}
              </p>
            )}
          </div>
          <div className="flex items-center gap-2 shrink-0">
            <button type="button" onClick={() => setShowHistory(true)} className="text-sm px-3 py-1 rounded-lg bg-white/15 hover:bg-white/25">
              🕘 Lịch sử
            </button>
            <button type="button" onClick={onClose} className="text-2xl hover:opacity-80 p-1">✕</button>
          </div>
        </div>

        {error && <div role="alert" className="m-4 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
        {loading && !detail && <p className="p-5 text-sm text-slate-500">Đang tải lịch trả…</p>}

        {detail && (
          <>
            <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 px-4 sm:px-5 py-3 border-b bg-slate-50 text-center">
              <Stat label="Dư nợ" value={formatVND(detail.remaining)} cls="text-rose-700" />
              <Stat label="Lãi suất hiện hành" value={`${Number(t.currentRate)}%/năm`} />
              <Stat label="Gốc mỗi kỳ" value={formatVND(t.currentInstallmentPrincipal)} />
              <Stat label={`Lãi cộng dồn (${detail.accruedDays} ngày)`} value={formatVND(detail.accruedInterest)} cls="text-orange-700" />
              <Stat label="Lãi đã trả · còn kỳ" value={`${formatVND(detail.interestPaidTotal)} · ${detail.remainingInstallments}`} />
            </div>

            <div className="flex gap-1 px-4 sm:px-5 pt-3 border-b overflow-x-auto">
              {TABS.map((x) => (
                <button
                  key={x.id}
                  type="button"
                  onClick={() => setTab(x.id)}
                  className={`px-3 py-2 text-sm whitespace-nowrap rounded-t-lg ${tab === x.id ? "bg-indigo-600 text-white" : "text-slate-600 hover:bg-slate-100"}`}
                >
                  {x.label}
                </button>
              ))}
            </div>

            <div className="flex-1 overflow-y-auto">
              {tab === "schedule" && <ScheduleTable installments={detail.installments} />}
              {tab === "prepay" && <PrepayForm detail={detail} liabilityId={liabilityId} accounts={accounts} onDone={changed} />}
              {tab === "rate" && <TermChangeForm kind="rate" liabilityId={liabilityId} detail={detail} onDone={changed} />}
              {tab === "principal" && <TermChangeForm kind="principal" liabilityId={liabilityId} detail={detail} onDone={changed} />}
              {tab === "reconcile" && <ReconcileForm liabilityId={liabilityId} remaining={detail.remaining} onDone={changed} />}
            </div>
          </>
        )}
      </div>

      {showHistory && (
        <LiabilityHistoryModal liability={{ id: liabilityId, name: detail?.name }} onClose={() => setShowHistory(false)} />
      )}
    </div>
  );
}

/** Một ô số liệu có nhãn. */
function Stat({ label, value, cls = "text-slate-800" }) {
  return (
    <div className="min-w-0">
      <div className="text-[11px] text-slate-500 truncate">{label}</div>
      <div className={`text-sm font-semibold truncate ${cls}`}>{value}</div>
    </div>
  );
}

/* ---------------- Lịch trả ---------------- */

/** Bảng lịch trả nợ từng kỳ. */
function ScheduleTable({ installments = [] }) {
  const [showPast, setShowPast] = useState(false);
  const currentRef = useRef(null);
  const currentNo = useMemo(
    () => installments.find((i) => !SETTLED.includes(i.status))?.installmentNo,
    [installments]
  );
  const rows = showPast ? installments : installments.filter((i) => i.status !== "PAID_BEFORE_TRACKING");
  const hiddenCount = installments.length - rows.length;

  useEffect(() => {
    currentRef.current?.scrollIntoView({ block: "center" });
  }, [currentNo]);

  return (
    <div className="p-3 sm:p-4">
      {hiddenCount > 0 && (
        <button type="button" onClick={() => setShowPast(true)} className="mb-2 text-xs text-indigo-600 hover:underline">
          Hiện {hiddenCount} kỳ đã trả trước khi theo dõi
        </button>
      )}
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="sticky top-0 bg-white text-[11px] uppercase text-slate-500">
            <tr className="border-b">
              <th className="py-2 pr-2 text-left">Kỳ</th>
              <th className="py-2 pr-2 text-left">Ngày đến hạn</th>
              <th className="py-2 pr-2 text-right">Ngày</th>
              <th className="py-2 pr-2 text-right">Gốc</th>
              <th className="py-2 pr-2 text-right">Lãi</th>
              <th className="py-2 pr-2 text-right">Tổng</th>
              <th className="py-2 pr-2 text-right">Dư nợ sau</th>
              <th className="py-2 text-left">Trạng thái</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((i) => {
              const b = statusLabel(i);
              const current = i.installmentNo === currentNo;
              return (
                <tr
                  key={i.installmentNo}
                  ref={current ? currentRef : null}
                  className={`border-b border-slate-100 ${current ? "bg-indigo-50" : ""} ${i.status === "PAID_BEFORE_TRACKING" ? "text-slate-400" : ""}`}
                >
                  <td className="py-1.5 pr-2">{i.installmentNo}</td>
                  <td className="py-1.5 pr-2 whitespace-nowrap">{fmtDate(i.dueDate)}</td>
                  <td className="py-1.5 pr-2 text-right">{i.interestDays}</td>
                  <td className="py-1.5 pr-2 text-right tabular-nums">{formatVND(i.principal)}</td>
                  <td className="py-1.5 pr-2 text-right tabular-nums">{formatVND(i.interest)}</td>
                  <td className="py-1.5 pr-2 text-right tabular-nums font-medium">{formatVND(i.total)}</td>
                  <td className="py-1.5 pr-2 text-right tabular-nums">{formatVND(i.closingBalance)}</td>
                  <td className="py-1.5">
                    <span className={`text-[11px] font-medium px-2 py-0.5 rounded-full whitespace-nowrap ${b.cls}`}>{b.text}</span>
                    {i.status === "PARTIAL" && (
                      <span className="ml-1 text-[11px] text-amber-700">thiếu {formatVND(i.total - i.paidPrincipal - i.paidInterest)}</span>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}

/* ---------------- Trả trước ---------------- */

/** Biểu mẫu trả trước hạn. */
function PrepayForm({ detail, liabilityId, accounts, onDone }) {
  const [amount, setAmount] = useState("");
  const [mode, setMode] = useState("SHORTEN_TERM");
  const [date, setDate] = useState(todayIso());
  const [accountFrom, setAccountFrom] = useState(accounts[0]?.id || "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const requestId = useRef(crypto?.randomUUID ? crypto.randomUUID() : `${Date.now()}`);

  useEffect(() => {
    if (!accountFrom && accounts.length) setAccountFrom(accounts[0].id);
  }, [accounts, accountFrom]);

  // Xem trước (ước tính): dư nợ sau trả, gốc mỗi kỳ mới hoặc số kỳ còn lại.
  const preview = useMemo(() => {
    const a = Number(amount) || 0;
    if (!a) return null;
    const after = Math.max(0, detail.remaining - a);
    const left = detail.installments.filter((i) => i.dueDate > date).length;
    const principal = detail.terms.currentInstallmentPrincipal;
    return {
      after,
      newPrincipal: defaultInstallmentPrincipal(after, left),
      left,
      shortenedCount: principal ? Math.ceil(after / principal) : 0,
    };
  }, [amount, date, detail]);

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      await loanApi.prepay(liabilityId, {
        requestId: requestId.current,
        amount: Number(amount),
        mode,
        accountFrom,
        date,
        closingMonth: date.slice(0, 7),
        ownerType: "FAMILY",
      });
      requestId.current = crypto?.randomUUID ? crypto.randomUUID() : `${Date.now()}`;
      setAmount("");
      onDone();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} className="p-5 space-y-4 max-w-xl">
      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <label className="text-xs text-slate-600">
          Số tiền trả trước gốc
          <input required inputMode="numeric" value={grouped(amount)} onChange={(e) => setAmount(digits(e.target.value))} className="input mt-1" />
        </label>
        <label className="text-xs text-slate-600">
          Ngày trả
          <input required type="date" value={date} onChange={(e) => setDate(e.target.value)} className="input mt-1" />
        </label>
        <label className="text-xs text-slate-600 sm:col-span-2">
          Từ tài khoản
          <select value={accountFrom} onChange={(e) => setAccountFrom(e.target.value)} className="select mt-1">
            {accounts.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
          </select>
        </label>
      </div>
      <fieldset className="space-y-2">
        <legend className="text-xs text-slate-600 mb-1">Cách tính lại lịch</legend>
        <label className="flex items-start gap-2 text-sm">
          <input type="radio" name="mode" checked={mode === "SHORTEN_TERM"} onChange={() => setMode("SHORTEN_TERM")} className="mt-1" />
          <span><b>Rút ngắn kỳ hạn</b> (mặc định): giữ gốc mỗi kỳ, trả xong sớm hơn.</span>
        </label>
        <label className="flex items-start gap-2 text-sm">
          <input type="radio" name="mode" checked={mode === "REDUCE_INSTALLMENT"} onChange={() => setMode("REDUCE_INSTALLMENT")} className="mt-1" />
          <span><b>Giảm số trả mỗi kỳ</b>: giữ ngày đến hạn cuối, gốc mỗi kỳ giảm.</span>
        </label>
      </fieldset>
      {preview && (
        <div className="rounded-lg bg-slate-50 p-3 text-sm text-slate-700 space-y-1">
          <div>Dư nợ sau trả: <b>{formatVND(preview.after)}</b></div>
          {mode === "REDUCE_INSTALLMENT" ? (
            <div>Gốc mỗi kỳ mới: <b>{formatVND(preview.newPrincipal)}</b> × {preview.left} kỳ, đến hạn cuối vẫn {fmtDate(detail.terms.maturityDate)}</div>
          ) : (
            <div>Gốc mỗi kỳ giữ {formatVND(detail.terms.currentInstallmentPrincipal)} · còn khoảng <b>{preview.shortenedCount}</b> kỳ</div>
          )}
          <div className="text-[11px] text-slate-500">Ước tính; lịch chính xác hiện ở tab "Lịch trả" sau khi lưu.</div>
        </div>
      )}
      <button type="submit" disabled={saving || !amount || !accountFrom} className="btn btn-primary disabled:opacity-50">
        {saving ? "Đang ghi…" : "Ghi trả trước"}
      </button>
    </form>
  );
}

/* ---------------- Đổi lãi suất / gốc mỗi kỳ ---------------- */

/** Biểu mẫu đổi lãi suất hoặc gốc mỗi kỳ. */
function TermChangeForm({ kind, liabilityId, detail, onDone }) {
  const isRate = kind === "rate";
  const [value, setValue] = useState("");
  const [effectiveDate, setEffectiveDate] = useState(todayIso());
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const changes = (detail.termChanges || []).filter((c) => c.kind === (isRate ? "RATE" : "INSTALLMENT_PRINCIPAL"));

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      const d = isRate
        ? await loanApi.changeRate(liabilityId, { annualRate: Number(String(value).replace(",", ".")), effectiveDate, reason })
        : await loanApi.changeInstallmentPrincipal(liabilityId, { installmentPrincipal: Number(value), effectiveDate, reason });
      setValue("");
      setReason("");
      onDone(d);
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="p-5 space-y-5">
      <form onSubmit={submit} className="space-y-3 max-w-xl">
        {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <label className="text-xs text-slate-600">
            {isRate ? "Lãi suất mới (%/năm)" : "Gốc mỗi kỳ mới (VND)"}
            {isRate ? (
              <input required inputMode="decimal" value={value} onChange={(e) => setValue(e.target.value)} className="input mt-1" />
            ) : (
              <input required inputMode="numeric" value={grouped(value)} onChange={(e) => setValue(digits(e.target.value))} className="input mt-1" />
            )}
          </label>
          <label className="text-xs text-slate-600">
            Áp dụng từ ngày
            <input required type="date" value={effectiveDate} onChange={(e) => setEffectiveDate(e.target.value)} className="input mt-1" />
          </label>
          <label className="text-xs text-slate-600 sm:col-span-2">
            Lý do *
            <input required value={reason} onChange={(e) => setReason(e.target.value)}
              placeholder={isRate ? "Ngân hàng điều chỉnh lãi thả nổi" : "Khớp lịch ngân hàng"} className="input mt-1" />
          </label>
        </div>
        <p className="text-[11px] text-slate-500">
          {isRate
            ? "Kỳ chứa ngày áp dụng tính lãi theo từng đoạn ngày với lãi suất tương ứng."
            : "Các kỳ có ngày đến hạn từ ngày áp dụng dùng gốc mới; kỳ cuối vẫn trả hết phần còn lại."}
        </p>
        <button type="submit" disabled={saving || !value || !reason.trim()} className="btn btn-primary disabled:opacity-50">
          {saving ? "Đang lưu…" : "Lưu thay đổi"}
        </button>
      </form>

      <div>
        <h4 className="text-xs font-semibold uppercase text-slate-500 mb-2">Lịch sử thay đổi</h4>
        <ul className="divide-y divide-slate-100 text-sm">
          {[...changes].reverse().map((c) => (
            <li key={c.id} className="py-1.5 flex items-center justify-between gap-3">
              <span className="min-w-0">
                <b>{isRate ? `${Number(c.value)}%/năm` : formatVND(c.value)}</b> từ {fmtDate(c.effectiveDate)}
                <span className="text-slate-500">
                  {c.source === "INITIAL" ? " · khai báo" : c.source === "PREPAYMENT" ? " · do trả trước" : ""}
                  {c.reason ? ` · ${c.reason}` : ""}
                </span>
              </span>
              <span className="text-[11px] text-slate-400 whitespace-nowrap">
                {c.createdByName || ""} {c.createdAt ? new Date(c.createdAt).toLocaleDateString("vi-VN") : ""}
              </span>
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}

/* ---------------- Đối chiếu ---------------- */

/** Biểu mẫu đối chiếu dư nợ với ngân hàng. */
function ReconcileForm({ liabilityId, remaining, onDone }) {
  const [bankBalance, setBankBalance] = useState("");
  const [result, setResult] = useState(null);
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const check = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      setResult(await loanApi.reconcile(liabilityId, { bankBalance: Number(bankBalance), confirmAdjustment: false }));
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  const confirm = async () => {
    setSaving(true);
    setError(null);
    try {
      const r = await loanApi.reconcile(liabilityId, { bankBalance: Number(bankBalance), confirmAdjustment: true, reason });
      setResult(r);
      setReason("");
      onDone();
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="p-5 space-y-4 max-w-xl">
      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
      <form onSubmit={check} className="flex flex-col sm:flex-row gap-3 sm:items-end">
        <label className="text-xs text-slate-600 flex-1">
          Dư nợ ngân hàng báo
          <input required inputMode="numeric" value={grouped(bankBalance)}
            onChange={(e) => { setBankBalance(digits(e.target.value)); setResult(null); }} className="input mt-1" />
        </label>
        <button type="submit" disabled={saving || bankBalance === ""} className="btn border border-slate-300 hover:bg-slate-50 disabled:opacity-50">
          So sánh
        </button>
      </form>
      <p className="text-xs text-slate-500">Dư nợ hệ thống: {formatVND(remaining)}</p>

      {result && result.difference === 0 && (
        <p className="text-sm text-emerald-700">Khớp với ngân hàng.</p>
      )}
      {result && result.adjusted && (
        <p className="text-sm text-emerald-700">Đã ghi điều chỉnh {formatVND(result.difference)}. Dư nợ = {formatVND(result.bankBalance)}.</p>
      )}
      {result && result.difference !== 0 && !result.adjusted && (
        <div className="rounded-lg border border-amber-300 bg-amber-50 p-3 space-y-2">
          <p className="text-sm text-amber-900">
            Chênh lệch: <b>{result.difference > 0 ? "+" : "−"}{formatVND(Math.abs(result.difference))}</b>{" "}
            (ngân hàng {formatVND(result.bankBalance)}, hệ thống {formatVND(result.systemBalance)}).
          </p>
          <input value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Lý do điều chỉnh (bắt buộc)" className="input" />
          <button type="button" onClick={confirm} disabled={saving || !reason.trim()} className="btn btn-primary disabled:opacity-50">
            Xác nhận ghi điều chỉnh
          </button>
        </div>
      )}
    </div>
  );
}
