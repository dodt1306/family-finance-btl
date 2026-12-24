import { useCallback, useEffect, useState } from "react";
import { advanceApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { formatVND } from "@/utils/money";
import { ErrorState, SkeletonList, StatusBadge } from "@/components/manage";

const FILTERS = [
  { value: "OPEN", label: "Còn phải hoàn" },
  { value: "PAID", label: "Đã hoàn" },
  { value: "ALL", label: "Tất cả" },
];

/** Ngày ISO sang dd/mm/yyyy. */
const shortDate = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}/${d.slice(0, 4)}` : "");
/** Khóa nhận diện khoản ứng. */
const keyOf = (it) => `${it.itemType}:${it.itemId}`;

/**
 * 011 US2: chi tiết tài khoản tạm ứng — trạng thái hoàn trả từng khoản (FR-017), các lần hoàn của một khoản
 * (FR-018) và nút hoàn nhanh một khoản (FR-019). reloadKey đổi (ví dụ số liệu tháng vừa tải lại) thì tải lại.
 */
export default function AdvanceDetailModal({ open, onClose, account, onRepayItem, reloadKey }) {
  const [filter, setFilter] = useState("OPEN");
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [expanded, setExpanded] = useState(null);
  const [repayments, setRepayments] = useState({});

  const load = useCallback(async () => {
    if (!account?.id) return;
    setLoading(true);
    setError(null);
    try {
      setData(await advanceApi.items(account.id, filter));
    } catch (err) {
      setError(describeApiError(err));
    } finally {
      setLoading(false);
    }
  }, [account?.id, filter]);

  useEffect(() => { if (open) load(); }, [open, load, reloadKey]);
  // Đổi tài khoản / mở lại / số liệu thay đổi: bỏ cache lịch sử hoàn.
  useEffect(() => { setRepayments({}); setExpanded(null); }, [account?.id, open, reloadKey]);
  useEffect(() => { if (open) setFilter("OPEN"); }, [open, account?.id]);

  useEffect(() => {
    if (!open) return undefined;
    const onKey = (e) => { if (e.key === "Escape") onClose?.(); };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  const toggleItem = async (it) => {
    const k = keyOf(it);
    if (expanded === k) {
      setExpanded(null);
      return;
    }
    setExpanded(k);
    if (repayments[k]) return;
    setRepayments((p) => ({ ...p, [k]: { loading: true } }));
    try {
      const r = await advanceApi.itemRepayments(account.id, it.itemType, it.itemId);
      setRepayments((p) => ({ ...p, [k]: { list: r?.repayments || [] } }));
    } catch (err) {
      setRepayments((p) => ({ ...p, [k]: { error: describeApiError(err) } }));
    }
  };

  if (!open) return null;

  const items = data?.items || [];
  const summary = data?.summary;

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/40 sm:items-center safe-area-inset"
      onClick={(e) => { if (e.target === e.currentTarget) onClose?.(); }}>
      <div role="dialog" aria-modal="true" aria-label="Chi tiết tạm ứng"
        className="flex h-[90vh] w-full flex-col overflow-hidden rounded-t-3xl bg-white shadow-xl sm:max-h-[85vh] sm:max-w-2xl sm:rounded-2xl">
        {/* Header */}
        <div className="flex flex-shrink-0 items-center justify-between border-b border-cyan-200 bg-cyan-50 px-3 py-2.5 sm:px-6 sm:py-4">
          <div className="min-w-0 flex-1">
            <h2 className="text-base font-bold text-cyan-800 sm:text-xl">Chi tiết tạm ứng</h2>
            <p className="truncate text-xs text-cyan-600 sm:text-sm">{account?.name}</p>
          </div>
          <button onClick={onClose} aria-label="Đóng"
            className="ml-2 flex-shrink-0 p-1 text-xl text-slate-400 hover:text-slate-600 sm:p-2 sm:text-2xl">✕</button>
        </div>

        {/* Bộ lọc */}
        <div className="flex flex-shrink-0 gap-1.5 border-b px-3 py-2 sm:px-6" role="tablist">
          {FILTERS.map((f) => (
            <button key={f.value} type="button" role="tab" aria-selected={filter === f.value}
              onClick={() => setFilter(f.value)}
              className={`rounded-full px-3 py-1 text-xs font-medium sm:text-sm ${filter === f.value
                ? "bg-cyan-600 text-white" : "bg-slate-100 text-slate-600 hover:bg-slate-200"}`}>
              {f.label}
            </button>
          ))}
        </div>

        {/* Danh sách */}
        <div className="flex-1 space-y-2 overflow-y-auto px-3 py-3 sm:px-6 sm:py-4">
          {loading && !data ? (
            <SkeletonList rows={4} />
          ) : error ? (
            <ErrorState message={error} onRetry={load} />
          ) : items.length === 0 ? (
            <div className="py-8 text-center text-sm text-slate-400">
              {filter === "OPEN" ? "Không còn khoản nào phải hoàn." : "Không có khoản nào."}
            </div>
          ) : (
            items.map((it) => {
              const k = keyOf(it);
              const open_ = expanded === k;
              const rp = repayments[k];
              return (
                <div key={k} className="rounded-lg border border-slate-200 transition hover:border-cyan-300">
                  <div className="flex items-start gap-2 p-2.5 sm:p-3">
                    <button type="button" onClick={() => toggleItem(it)} aria-expanded={open_}
                      className="min-w-0 flex-1 text-left">
                      <div className="flex items-center gap-2 text-xs sm:text-sm">
                        <span className="text-slate-400">{open_ ? "▾" : "▸"}</span>
                        <span className="flex-shrink-0 text-slate-400">{shortDate(it.date)}</span>
                        <span className="truncate text-slate-700">{it.description}</span>
                      </div>
                      <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 pl-5 text-xs text-slate-500">
                        <StatusBadge status={`ADV_${it.status}`} />
                        <span>Gốc {formatVND(it.amount)}</span>
                        {it.paid > 0 && <span>Đã hoàn {formatVND(it.paid)}</span>}
                      </div>
                    </button>
                    <div className="flex flex-shrink-0 flex-col items-end gap-1.5">
                      <span className="whitespace-nowrap font-semibold tabular-nums text-cyan-700">
                        {formatVND(it.remaining)}
                      </span>
                      {it.remaining > 0 && onRepayItem && (
                        <button type="button" onClick={() => onRepayItem(it)}
                          className="btn btn-sm bg-cyan-600 px-2 py-1 text-xs text-white hover:bg-cyan-700">
                          Hoàn trả
                        </button>
                      )}
                    </div>
                  </div>
                  {open_ && (
                    <div className="border-t bg-slate-50 px-3 py-2 pl-8 text-xs">
                      {rp?.loading ? (
                        <span className="text-slate-400">Đang tải…</span>
                      ) : rp?.error ? (
                        <span className="text-rose-600">{rp.error}</span>
                      ) : !rp?.list?.length ? (
                        <span className="text-slate-400">Chưa có lần hoàn nào.</span>
                      ) : (
                        <ul className="space-y-1">
                          {rp.list.map((r, i) => (
                            <li key={`${r.transactionId || "o"}-${i}`} className="flex items-baseline justify-between gap-2">
                              <span className="min-w-0 truncate text-slate-600">
                                {shortDate(r.date)}
                                {r.fromAccount?.name ? ` · từ ${r.fromAccount.name}` : ""}
                                {r.createdBy?.displayName ? ` · ${r.createdBy.displayName}` : ""}
                                {r.kind === "AUTO" && (
                                  <span className="ml-1.5 rounded bg-slate-200 px-1 py-0.5 text-[10px] text-slate-600">Tự phân bổ</span>
                                )}
                              </span>
                              <span className="flex-shrink-0 font-medium tabular-nums text-emerald-700">{formatVND(r.amount)}</span>
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>

        {/* Footer: ba con số tổng luôn tính trên mọi khoản */}
        {summary && (
          <div className="flex-shrink-0 border-t bg-slate-50 px-3 py-2.5 sm:px-6 sm:py-3">
            <div className="grid grid-cols-3 gap-2 text-center">
              <div>
                <div className="text-[11px] text-slate-500 sm:text-xs">Đã tạm ứng</div>
                <div className="text-sm font-semibold tabular-nums text-slate-800">{formatVND(summary.totalAdvanced)}</div>
              </div>
              <div>
                <div className="text-[11px] text-slate-500 sm:text-xs">Đã hoàn</div>
                <div className="text-sm font-semibold tabular-nums text-emerald-700">{formatVND(summary.totalRepaid)}</div>
              </div>
              <div>
                <div className="text-[11px] text-slate-500 sm:text-xs">Còn phải hoàn</div>
                <div className="text-sm font-bold tabular-nums text-cyan-800">{formatVND(summary.totalRemaining)}</div>
              </div>
            </div>
            {summary.unallocated > 0 && (
              <p className="mt-1.5 text-center text-xs text-slate-500">Tiền hoàn chưa gắn: {formatVND(summary.unallocated)}</p>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
