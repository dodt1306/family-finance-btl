import { useEffect, useState } from "react";
import SidePanel from "@/components/SidePanel";
import { ErrorState, SkeletonList } from "@/components/manage";
import { gmailApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";
import { useNavigation } from "@/contexts/NavigationContext";
import { OUTCOME_LABEL, TRIGGER_LABEL } from "@/utils/gmailStatus";
import { formatDateTime } from "@/utils/text";
import SyncResultSummary from "./SyncResultSummary";
import { refName } from "@/utils/userRef";

/** 009 T068: chi tiết một lượt đồng bộ — các email đã xử lý; email có đơn mở được trang Đơn hàng (FR-023). */
export default function SyncRunDetailPanel({ runId, onClose }) {
  const { navigate } = useNavigation();
  const [run, setRun] = useState(null);
  const [error, setError] = useState(null);

  const load = async (id) => {
    setRun(null);
    setError(null);
    try {
      setRun(await gmailApi.getRun(id));
    } catch (e) {
      setError(describeApiError(e));
    }
  };

  useEffect(() => {
    if (runId) load(runId);
  }, [runId]);

  return (
    <SidePanel open={Boolean(runId)} title="Chi tiết lượt đồng bộ" onClose={onClose} width="sm:max-w-lg">
      {error && <ErrorState message={error} onRetry={() => load(runId)} />}
      {!run && !error && <SkeletonList rows={4} />}
      {run && (
        <div className="space-y-3">
          <div className="space-y-1 text-sm text-slate-700">
            <p className="font-medium text-slate-900">{run.mailboxEmail || "Hộp thư đã hủy liên kết"}</p>
            <p className="text-xs text-slate-500">
              {TRIGGER_LABEL[run.trigger] || run.trigger}
              {run.triggeredBy ? ` bởi ${refName(run.triggeredBy)}` : ""} · {formatDateTime(run.startedAt)}
              {run.durationMs != null ? ` · ${Math.max(1, Math.round(run.durationMs / 1000))} giây` : ""}
            </p>
          </div>
          <SyncResultSummary run={run} />
          {run.previouslyKnownCount > 0 && (
            <p className="text-xs text-slate-500">{run.previouslyKnownCount} email đã nhập trước đó.</p>
          )}
          {(run.items || []).length === 0 ? (
            <p className="rounded-xl border border-dashed border-slate-300 bg-white px-4 py-6 text-center text-sm text-slate-500">
              Lượt này không xử lý email mới nào.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-white">
              {run.items.map((it) => {
                const o = OUTCOME_LABEL[it.outcome] || { label: it.outcome, cls: "text-slate-600" };
                return (
                  <li key={it.messageRef} className="space-y-0.5 px-3 py-2.5">
                    <p className="truncate text-sm text-slate-800" title={it.subject || undefined}>{it.subject || "(Không có tiêu đề)"}</p>
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs">
                      <span className={`font-medium ${o.cls}`}>{o.label}</span>
                      {it.receivedAt && <span className="text-slate-500">{formatDateTime(it.receivedAt)}</span>}
                      {it.autoAttached && <span className="text-indigo-600">Đã tự gắn khoản nợ</span>}
                      {it.orderCode && (
                        <button type="button" className="font-medium text-indigo-600 hover:underline"
                          onClick={() => { onClose(); navigate("orders", { initialQuery: it.orderCode }); }}>
                          Mở đơn {it.orderCode}
                        </button>
                      )}
                    </div>
                    {it.reason?.message && <p className="text-xs text-rose-700">{it.reason.message}</p>}
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      )}
    </SidePanel>
  );
}
