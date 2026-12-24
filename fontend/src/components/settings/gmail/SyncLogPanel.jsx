import { forwardRef, useCallback, useEffect, useState } from "react";
import { History, Loader2 } from "lucide-react";
import { gmailApi } from "@/api/api";
import { ErrorState } from "@/components/manage";
import { describeApiError } from "@/utils/apiErrors";
import { RUN_STATUS, TRIGGER_LABEL } from "@/utils/gmailStatus";
import { formatDateTime } from "@/utils/text";
import SyncResultSummary from "./SyncResultSummary";
import SyncRunDetailPanel from "./SyncRunDetailPanel";

const PAGE_SIZE = 20;

/**
 * 009 T068: nhật ký đồng bộ — lọc theo hộp thư, "Ẩn lượt không có gì mới" (mặc định bật, R18), "Xem thêm".
 * linkFilter / onLinkFilter: bộ lọc hộp thư do GmailSection giữ (thẻ "Xem nhật ký" đặt sẵn). reloadKey đổi → tải lại.
 */
const SyncLogPanel = forwardRef(function SyncLogPanel({ links, linkFilter, onLinkFilter, reloadKey }, ref) {
  const [onlyChanges, setOnlyChanges] = useState(true);
  const [items, setItems] = useState([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [openRunId, setOpenRunId] = useState(null);

  const load = useCallback(async (nextPage) => {
    setLoading(true);
    setError(null);
    try {
      const res = await gmailApi.listRuns({ linkId: linkFilter || undefined, onlyChanges, page: nextPage, size: PAGE_SIZE });
      const list = Array.isArray(res?.items) ? res.items : [];
      setItems((prev) => (nextPage === 0 ? list : [...prev, ...list]));
      setPage(nextPage);
      setHasMore(Boolean(res?.hasMore));
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setLoading(false);
    }
  }, [linkFilter, onlyChanges]);

  useEffect(() => {
    load(0);
  }, [load, reloadKey]);

  return (
    <section ref={ref} className="rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header className="flex flex-col gap-2 border-b border-slate-100 px-4 py-3 sm:flex-row sm:items-center">
        <h3 className="flex items-center gap-2 font-semibold text-slate-800">
          <History className="h-4 w-4 text-slate-400" aria-hidden="true" /> Nhật ký đồng bộ
        </h3>
        <div className="flex flex-wrap items-center gap-3 sm:ml-auto">
          <select className="select !w-auto !py-1.5 text-sm" value={linkFilter || ""} aria-label="Lọc theo hộp thư"
            onChange={(e) => onLinkFilter(e.target.value ? Number(e.target.value) : null)}>
            <option value="">Mọi hộp thư</option>
            {links.map((l) => <option key={l.id} value={l.id}>{l.label || l.email || `Gmail #${l.id}`}</option>)}
          </select>
          <label className="inline-flex items-center gap-2 text-sm text-slate-600">
            <input type="checkbox" className="h-4 w-4 rounded border-slate-300" checked={onlyChanges}
              onChange={(e) => setOnlyChanges(e.target.checked)} />
            Ẩn lượt không có gì mới
          </label>
        </div>
      </header>

      {error && <div className="p-4"><ErrorState message={error} onRetry={() => load(0)} /></div>}

      {!error && items.length === 0 && !loading && (
        <p className="px-4 py-8 text-center text-sm text-slate-500">
          {onlyChanges ? "Chưa có lượt đồng bộ nào có thay đổi." : "Chưa có lượt đồng bộ nào."}
        </p>
      )}

      {items.length > 0 && (
        <ul className="divide-y divide-slate-100">
          {items.map((r) => {
            const st = RUN_STATUS[r.status] || { label: r.status, cls: "bg-slate-100 text-slate-600" };
            return (
              <li key={r.id}>
                <button type="button" onClick={() => setOpenRunId(r.id)}
                  className="flex w-full flex-col gap-1 px-4 py-2.5 text-left hover:bg-slate-50 sm:flex-row sm:items-center sm:gap-3">
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm text-slate-800">
                      <span className="font-medium">{formatDateTime(r.startedAt)}</span>
                      <span className="text-slate-500"> · {r.mailboxEmail || "Hộp thư đã hủy"} · {TRIGGER_LABEL[r.trigger] || r.trigger}</span>
                      {r.durationMs != null && <span className="text-slate-400"> · {Math.max(1, Math.round(r.durationMs / 1000))}s</span>}
                    </p>
                    <SyncResultSummary run={r} compact />
                  </div>
                  <span className={`inline-flex shrink-0 self-start rounded-full px-2 py-0.5 text-[11px] font-medium sm:self-auto ${st.cls}`}>
                    {st.label}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      )}

      {(hasMore || loading) && (
        <div className="border-t border-slate-100 px-4 py-2 text-center">
          <button type="button" disabled={loading} onClick={() => load(page + 1)}
            className="inline-flex items-center gap-1.5 text-sm font-medium text-indigo-600 hover:underline disabled:opacity-60">
            {loading && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />} {loading ? "Đang tải…" : "Xem thêm"}
          </button>
        </div>
      )}

      <SyncRunDetailPanel runId={openRunId} onClose={() => setOpenRunId(null)} />
    </section>
  );
});

export default SyncLogPanel;
