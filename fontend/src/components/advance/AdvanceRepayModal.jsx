import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { advanceApi } from "@/api/api";
import { useToast } from "@/contexts/ToastContext";
import { describeApiError } from "@/utils/apiErrors";
import { formatVND } from "@/utils/money";
import { uuid } from "@/utils/uuid";
import { ErrorState, MoneyInput, SkeletonList } from "@/components/manage";
import {
  clampSelection, itemKey, selectAll, suggestFifo, toLines, totalOf, validateLine,
} from "@/utils/advanceAllocation";

/** Ngày hôm nay dạng ISO. */
const today = () => new Date().toISOString().slice(0, 10);
/** Ngày ISO sang dd/mm. */
const shortDate = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}` : "");

/**
 * 011 US1 / US3: hoàn trả tạm ứng theo từng khoản (contracts/api.md §D).
 * Chọn một, nhiều hoặc tất cả khoản; sửa số tiền từng dòng (hoàn một phần); hoặc nhập tổng để tự chọn
 * khoản cũ nhất trước. Xác nhận ghi MỘT giao dịch chuyển tiền kèm phân bổ. Footer (tổng + nút) luôn nhìn thấy.
 * preselect: [{ itemType, itemId }] — mở với các khoản này được chọn sẵn (FR-019).
 */
export default function AdvanceRepayModal({ open, account, cashAccounts = [], preselect, onClose, onDone }) {
  const toast = useToast();
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState(null);
  const [selection, setSelection] = useState(() => new Map());
  const [touched, setTouched] = useState(() => new Set());
  const [fromId, setFromId] = useState("");
  const [date, setDate] = useState(today());
  const [note, setNote] = useState("");
  const [fifoTotal, setFifoTotal] = useState("");
  const [fifoHint, setFifoHint] = useState(null);
  const [busy, setBusy] = useState(false);
  const [submitError, setSubmitError] = useState(null);
  const requestIdRef = useRef(null);

  const sources = useMemo(() => cashAccounts.filter((a) => a.type === "CASH"), [cashAccounts]);
  const items = useMemo(() => data?.items || [], [data]);

  const load = useCallback(async (keepSelection) => {
    if (!account?.id) return;
    setLoading(true);
    setLoadError(null);
    try {
      const d = await advanceApi.items(account.id, "OPEN");
      setData(d);
      const list = d?.items || [];
      if (keepSelection) {
        setSelection((prev) => clampSelection(list, prev));
      } else if (preselect?.length) {
        const wanted = new Set(preselect.map((p) => `${p.itemType}:${p.itemId}`));
        setSelection(new Map(list.filter((it) => wanted.has(itemKey(it))).map((it) => [itemKey(it), it.remaining])));
      } else {
        setSelection(new Map());
      }
    } catch (err) {
      setLoadError(describeApiError(err));
    } finally {
      setLoading(false);
    }
  }, [account?.id, preselect]);

  // Mỗi lần mở: requestId mới, form về mặc định, tải danh sách khoản còn phải hoàn.
  useEffect(() => {
    if (!open) return;
    requestIdRef.current = uuid();
    setDate(today());
    setNote("");
    setFifoTotal("");
    setFifoHint(null);
    setSubmitError(null);
    setTouched(new Set());
    setFromId((prev) => (sources.some((a) => a.id === prev) ? prev : sources[0]?.id || ""));
    load(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, account?.id]);

  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => { if (e.key === "Escape" && !busy) onClose?.(); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, busy, onClose]);

  const total = totalOf(selection);
  const lineErrors = useMemo(() => {
    const errs = new Map();
    for (const it of items) {
      const k = itemKey(it);
      if (selection.has(k)) {
        const e = validateLine(selection.get(k), it.remaining);
        if (e) errs.set(k, e);
      }
    }
    return errs;
  }, [items, selection]);
  const allSelected = items.length > 0 && items.every((it) => selection.has(itemKey(it)));
  const source = sources.find((a) => a.id === fromId);
  const canSubmit = total > 0 && lineErrors.size === 0 && !!fromId && !!date && !busy;

  const toggle = (it) => {
    const k = itemKey(it);
    setSelection((prev) => {
      const next = new Map(prev);
      if (next.has(k)) next.delete(k);
      else next.set(k, it.remaining);
      return next;
    });
  };

  const setAmount = (it, v) => {
    const k = itemKey(it);
    setSelection((prev) => new Map(prev).set(k, v === "" ? "" : Number(v)));
  };

  const toggleAll = () => setSelection(allSelected ? new Map() : selectAll(items));

  const applyFifo = () => {
    const r = suggestFifo(items, fifoTotal);
    setSelection(r.selection);
    setTouched(new Set());
    setFifoHint(r.capped ? `Đã giới hạn về tổng còn phải hoàn: ${formatVND(r.applied)} đ` : null);
  };

  const submit = async () => {
    if (!canSubmit) return;
    setBusy(true);
    setSubmitError(null);
    try {
      const result = await advanceApi.repay(account.id, {
        requestId: requestIdRef.current,
        fromAccountId: fromId,
        date,
        ...(note.trim() && { note: note.trim() }),
        lines: toLines(items, selection),
      });
      toast.success(`Đã hoàn trả ${formatVND(total)} đ cho ${selection.size} khoản`);
      onDone?.(result);
    } catch (err) {
      if (err?.code === "ADVANCE_ITEM_CHANGED") {
        // Người khác vừa hoàn: lần gửi này chưa ghi gì — tạo requestId mới, tải lại, kẹp số tiền về số còn lại mới.
        requestIdRef.current = uuid();
        await load(true);
      }
      setSubmitError(describeApiError(err));
    } finally {
      setBusy(false);
    }
  };

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/50 p-0 sm:items-center sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget && !busy) onClose?.(); }}
    >
      <div role="dialog" aria-modal="true" aria-label={`Hoàn trả cho ${account?.name || ""}`}
        className="flex max-h-[92vh] w-full flex-col overflow-hidden rounded-t-2xl bg-slate-50 shadow-2xl sm:max-w-2xl sm:rounded-2xl">
        {/* Header */}
        <div className="flex items-start justify-between gap-3 border-b bg-white px-4 py-3 sm:px-5">
          <div className="min-w-0">
            <h2 className="font-bold text-slate-800">Hoàn trả cho {account?.name}</h2>
            <p className="mt-0.5 text-xs text-slate-500">
              Chọn các khoản cần hoàn{data?.summary ? ` · Còn phải hoàn ${formatVND(data.summary.totalRemaining)} đ` : ""}
            </p>
          </div>
          <button type="button" onClick={onClose} disabled={busy} aria-label="Đóng"
            className="-mt-1 p-1 text-xl text-slate-400 hover:text-slate-700">✕</button>
        </div>

        {/* Nội dung cuộn */}
        <div className="flex-1 space-y-4 overflow-y-auto p-4 sm:p-5">
          {loading && !data ? (
            <SkeletonList rows={3} />
          ) : loadError ? (
            <ErrorState message={loadError} onRetry={() => load(false)} />
          ) : items.length === 0 ? (
            <p className="rounded-xl bg-white p-4 text-center text-sm text-slate-500">Không còn khoản nào phải hoàn.</p>
          ) : (
            <>
              {/* Hoàn theo số tiền (US3) */}
              <div className="rounded-xl border border-slate-200 bg-white p-3">
                <p className="mb-2 text-xs font-medium text-slate-600">Hoàn theo số tiền (tự chọn khoản cũ nhất trước)</p>
                <div className="flex gap-2">
                  <div className="flex-1">
                    <MoneyInput value={fifoTotal} onChange={setFifoTotal} placeholder="Nhập tổng số tiền"
                      onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); applyFifo(); } }} />
                  </div>
                  <button type="button" onClick={applyFifo} disabled={!fifoTotal}
                    className="btn btn-sm shrink-0 border border-slate-300 bg-white hover:bg-slate-50 disabled:opacity-50">
                    Tự chọn
                  </button>
                </div>
                {fifoHint && <p className="mt-1.5 text-xs text-amber-700">{fifoHint}</p>}
              </div>

              {/* Danh sách khoản */}
              <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
                <label className="flex cursor-pointer items-center gap-2 border-b bg-slate-50 px-3 py-2 text-sm font-medium text-slate-700">
                  <input type="checkbox" checked={allSelected} onChange={toggleAll} className="h-4 w-4 accent-cyan-600" />
                  Chọn tất cả ({items.length} khoản)
                </label>
                <ul className="divide-y">
                  {items.map((it) => {
                    const k = itemKey(it);
                    const checked = selection.has(k);
                    const err = touched.has(k) ? lineErrors.get(k) : null;
                    return (
                      <li key={k} className={`px-3 py-2.5 ${checked ? "bg-cyan-50/60" : ""}`}>
                        <label className="flex cursor-pointer items-start gap-2.5">
                          <input type="checkbox" checked={checked} onChange={() => toggle(it)}
                            className="mt-1 h-4 w-4 shrink-0 accent-cyan-600" />
                          <span className="min-w-0 flex-1">
                            <span className="flex items-baseline justify-between gap-2">
                              <span className="truncate text-sm text-slate-800">
                                <span className="mr-1.5 text-xs text-slate-400">{shortDate(it.date)}</span>
                                {it.description}
                              </span>
                              <span className="shrink-0 text-sm font-semibold tabular-nums text-cyan-700">
                                {formatVND(it.remaining)}
                              </span>
                            </span>
                            <span className="block text-xs text-slate-500">
                              Gốc {formatVND(it.amount)}{it.paid > 0 ? ` · Đã hoàn ${formatVND(it.paid)}` : ""}
                            </span>
                          </span>
                        </label>
                        {checked && (
                          <div className="mt-2 pl-6">
                            <MoneyInput value={selection.get(k)} onChange={(v) => setAmount(it, v)}
                              onBlur={() => setTouched((p) => new Set(p).add(k))}
                              aria-label={`Số tiền hoàn cho ${it.description}`}
                              className={err ? "border-rose-400" : ""} />
                            {err && <p className="mt-1 text-xs text-rose-600">{err}</p>}
                          </div>
                        )}
                      </li>
                    );
                  })}
                </ul>
              </div>

              {/* Nguồn, ngày, ghi chú */}
              <div className="grid gap-3 sm:grid-cols-2">
                <label className="block">
                  <span className="mb-1 block text-xs font-medium text-slate-600">Tài khoản nguồn</span>
                  <select className="select" value={fromId} onChange={(e) => setFromId(e.target.value)}>
                    {sources.length === 0 && <option value="">Chưa có tài khoản chi tiêu</option>}
                    {sources.map((a) => (
                      <option key={a.id} value={a.id}>{a.name} ({formatVND(a.balance)})</option>
                    ))}
                  </select>
                  {source && total > source.balance && (
                    <span className="mt-1 block text-xs text-amber-700">
                      Tài khoản nguồn chỉ còn {formatVND(Math.max(0, source.balance))} đ
                    </span>
                  )}
                </label>
                <label className="block">
                  <span className="mb-1 block text-xs font-medium text-slate-600">Ngày hoàn trả</span>
                  <input type="date" className="input" value={date} onChange={(e) => setDate(e.target.value)} />
                </label>
                <label className="block sm:col-span-2">
                  <span className="mb-1 block text-xs font-medium text-slate-600">Ghi chú</span>
                  <input type="text" className="input" value={note} maxLength={255} onChange={(e) => setNote(e.target.value)}
                    placeholder={`Để trống: tự ghi "Hoàn trả ${account?.name || ""}: n khoản"`} />
                </label>
              </div>
            </>
          )}

          {submitError && (
            <p role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{submitError}</p>
          )}
        </div>

        {/* Footer cố định (FR-027) */}
        <div className="flex items-center justify-between gap-3 border-t bg-white px-4 py-3 sm:px-5">
          <div className="min-w-0">
            <div className="text-xs text-slate-500">Tổng hoàn trả{selection.size > 0 ? ` · ${selection.size} khoản` : ""}</div>
            <div className="text-lg font-bold tabular-nums text-cyan-800">{formatVND(total)} đ</div>
          </div>
          <div className="flex shrink-0 gap-2">
            <button type="button" onClick={onClose} disabled={busy}
              className="btn btn-sm border border-slate-300 bg-white hover:bg-slate-50">Hủy</button>
            <button type="button" onClick={submit} disabled={!canSubmit}
              className="btn btn-sm bg-cyan-600 text-white hover:bg-cyan-700 disabled:opacity-50">
              {busy ? "Đang ghi…" : "Hoàn trả"}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
