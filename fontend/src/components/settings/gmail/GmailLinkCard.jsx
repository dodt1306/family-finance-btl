import { useEffect, useRef, useState } from "react";
import { AlertTriangle, Loader2, RefreshCw, RotateCcw } from "lucide-react";
import { ActionMenu, StatusBadge } from "@/components/manage";
import { badgeStatus, RUN_STATUS } from "@/utils/gmailStatus";
import { formatDate, futureTime, relativeTime } from "@/utils/text";
import SyncResultSummary from "./SyncResultSummary";
import { refName } from "@/utils/userRef";

/** Dòng "Tiếp theo: …" hoặc lý do không có lượt tự động tiếp theo. */
function nextSyncText(link) {
  if (link.status === "NEEDS_RECONNECT") return "Cần kết nối lại để tiếp tục đồng bộ";
  if (link.paused) return "Tạm dừng đồng bộ tự động";
  if (link.autoSyncEnabled === false) return "Tự động đồng bộ đang tắt";
  return link.nextSyncAt ? `Tiếp theo: ${futureTime(link.nextSyncAt)}` : null;
}

/**
 * "Lần gần nhất: 5 phút trước · 3 đơn mới · 1 email lỗi" (FR-007, T100): thời điểm + kết quả lượt gần nhất.
 * Trả { text, tone } — tone "warn" khi lượt còn dở / có email lỗi, "bad" khi lượt lỗi.
 */
function lastSyncText(last) {
  const at = last?.finishedAt || last?.startedAt;
  if (!at) return { text: "Lần gần nhất: chưa có", tone: null };
  const parts = [`Lần gần nhất: ${relativeTime(at)}`];
  if (last.status === "RUNNING") return { text: `${parts[0]} · đang chạy`, tone: null };
  if (last.status === "FAILED") return { text: `${parts[0]} · ${RUN_STATUS.FAILED.label.toLowerCase()}`, tone: "bad" };
  if (last.status === "CANCELLED") return { text: `${parts[0]} · ${RUN_STATUS.CANCELLED.label.toLowerCase()}`, tone: null };
  parts.push(last.createdCount > 0 ? `${last.createdCount} đơn mới` : "không có đơn mới");
  if (last.failedCount > 0) parts.push(`${last.failedCount} email lỗi`);
  if (last.status === "PARTIAL") parts.push(RUN_STATUS.PARTIAL.label.toLowerCase());
  return { text: parts.join(" · "), tone: last.failedCount > 0 || last.status === "PARTIAL" ? "warn" : null };
}

/** Dòng phụ về người liên kết / kết nối lại gần nhất (FR-007). */
function linkedByText(link) {
  const when = formatDate(link.linkedAt);
  if (!link.linkedBy) return `Liên kết ${when}`;
  return `${link.relinked ? "Kết nối lại" : "Liên kết"} bởi ${refName(link.linkedBy)} · ${when}`;
}

/**
 * 009 T056 / T069 / T076: thẻ một liên kết Gmail.
 * running: lượt đang chạy (client đang theo dõi) hoặc currentRunId từ server; recentResult: lượt vừa xong.
 */
export default function GmailLinkCard({
  link, highlight, running, recentResult,
  onReconnect, onRename, onUnlink, onSync, onPause, onShowLog,
}) {
  const ref = useRef(null);
  const [flash, setFlash] = useState(false);

  useEffect(() => {
    if (!highlight || !ref.current) return undefined;
    ref.current.scrollIntoView({ behavior: "smooth", block: "center" });
    setFlash(true);
    const t = setTimeout(() => setFlash(false), 2000);
    return () => clearTimeout(t);
  }, [highlight]);

  const needsReconnect = link.status === "NEEDS_RECONNECT";
  const isRunning = Boolean(running) || Boolean(link.currentRunId) || link.displayStatus === "SYNCING" || link.displayStatus === "INITIAL_SYNCING";
  const title = link.label || link.email || "Gmail";
  const next = nextSyncText(link);
  const last = lastSyncText(link.lastSync);
  const initial = (link.label || link.email || "G").charAt(0).toUpperCase();
  const imported = link.ordersImported || { total: 0, last30Days: 0 };

  const border = flash ? "border-indigo-400 ring-2 ring-indigo-200"
    : link.attention ? "border-rose-300" : "border-slate-200";

  return (
    <article ref={ref} className={`rounded-2xl border bg-white p-4 shadow-sm transition ${border}`}>
      <div className="flex items-start gap-3">
        <span className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-base font-bold ${
          needsReconnect ? "bg-rose-50 text-rose-600" : "bg-indigo-50 text-indigo-700"}`} aria-hidden="true">
          {initial}
        </span>

        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="truncate font-semibold text-slate-900">{title}</h3>
            <StatusBadge status={badgeStatus(link.displayStatus)} text={link.displayLabel || undefined} />
          </div>
          {link.label && link.email && <p className="truncate text-xs text-slate-500">{link.email}</p>}
          {!link.email && <p className="text-xs italic text-slate-400">Đang xác minh địa chỉ…</p>}
          <p className="mt-0.5 text-xs text-slate-500">{linkedByText(link)}</p>

          <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600">
            <span className={last.tone === "bad" ? "text-rose-700" : last.tone === "warn" ? "text-amber-700" : undefined}>
              {last.text}
            </span>
            {next && <span>{next}</span>}
            <span>Đã nhập {imported.total} đơn ({imported.last30Days} trong 30 ngày)</span>
          </div>

          {link.lastError?.message && (
            <p className={`mt-2 flex items-start gap-1.5 rounded-lg px-2.5 py-1.5 text-xs ${
              needsReconnect ? "bg-rose-50 text-rose-700" : "bg-amber-50 text-amber-800"}`}>
              <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span>
                {link.lastError.message}
                {link.lastError.at ? ` · ${relativeTime(link.lastError.at)}` : ""}
                {!needsReconnect && link.consecutiveFailures >= 5 ? ` · lỗi ${link.consecutiveFailures} lượt liên tiếp` : ""}
              </span>
            </p>
          )}

          {recentResult && !isRunning && <div className="mt-2"><SyncResultSummary run={recentResult} /></div>}
        </div>

        <div className="flex shrink-0 items-center gap-1">
          {needsReconnect ? (
            <button type="button" onClick={() => onReconnect(link)}
              className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
              <RotateCcw className="h-4 w-4" aria-hidden="true" />
              <span className="hidden sm:inline">Kết nối lại</span>
            </button>
          ) : onSync ? (
            <button type="button" onClick={() => onSync(link)} disabled={isRunning}
              className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 disabled:opacity-60"
              title="Đồng bộ ngay">
              {isRunning ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : <RefreshCw className="h-4 w-4" aria-hidden="true" />}
              <span className="hidden sm:inline">{isRunning ? "Đang đồng bộ…" : "Đồng bộ ngay"}</span>
            </button>
          ) : null}
          <ActionMenu items={[
            { label: "Đổi nhãn", onClick: () => onRename(link) },
            { label: link.paused ? "Tiếp tục đồng bộ" : "Tạm dừng", onClick: () => onPause?.(link, !link.paused), hidden: !onPause || needsReconnect },
            { label: "Xem nhật ký", onClick: () => onShowLog?.(link), hidden: !onShowLog },
            { label: "Kết nối lại", onClick: () => onReconnect(link), hidden: needsReconnect },
            { label: "Hủy liên kết", onClick: () => onUnlink(link), danger: true },
          ]} />
        </div>
      </div>
    </article>
  );
}
