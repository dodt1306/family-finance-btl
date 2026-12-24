import { History } from "lucide-react";
import { describe } from "@/utils/familyActivity";
import { formatDateTime, relativeTime } from "@/utils/text";

/** 010 contracts/ui-flows.md §5 (FR-034): hoạt động gần đây, mới nhất trước, "Xem thêm" theo con trỏ. */
export default function FamilyActivityFeed({ activities, hasMore, loadingMore, onLoadMore }) {
  return (
    <section className="rounded-2xl border border-slate-200 bg-white shadow-sm" aria-labelledby="activity-title">
      <header className="flex items-center gap-2 border-b border-slate-100 px-4 py-3">
        <History className="h-4 w-4 text-slate-400" aria-hidden="true" />
        <h3 id="activity-title" className="font-semibold text-slate-800">Hoạt động gần đây</h3>
      </header>
      {activities.length === 0 ? (
        <p className="px-4 py-6 text-center text-sm text-slate-500">Chưa có hoạt động nào.</p>
      ) : (
        <ol className="divide-y divide-slate-100">
          {activities.map((a) => (
            <li key={a.id} className="flex items-start gap-3 px-4 py-2.5 text-sm">
              <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-slate-300" aria-hidden="true" />
              <span className="min-w-0 flex-1 text-slate-700">{describe(a)}</span>
              <time dateTime={a.occurredAt} title={formatDateTime(a.occurredAt)} className="shrink-0 text-xs text-slate-500">
                {relativeTime(a.occurredAt)}
              </time>
            </li>
          ))}
        </ol>
      )}
      {hasMore && (
        <div className="border-t border-slate-100 px-4 py-2 text-center">
          <button type="button" onClick={onLoadMore} disabled={loadingMore} className="text-sm font-medium text-indigo-600 hover:text-indigo-700 disabled:opacity-60">
            {loadingMore ? "Đang tải…" : "Xem thêm"}
          </button>
        </div>
      )}
    </section>
  );
}
