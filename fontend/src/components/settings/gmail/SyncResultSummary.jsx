import { RUN_STATUS } from "@/utils/gmailStatus";

/** 009 T066: "Tìm thấy 8 · Đơn mới 3 · Bỏ qua 5 · Lỗi 0" (+ còn chờ, + lỗi chung), màu theo trạng thái lượt. */
export default function SyncResultSummary({ run, compact = false }) {
  if (!run) return null;
  const tone = run.status === "FAILED" ? "border-rose-200 bg-rose-50 text-rose-800"
    : run.status === "PARTIAL" ? "border-amber-200 bg-amber-50 text-amber-800"
    : run.status === "CANCELLED" ? "border-slate-200 bg-slate-50 text-slate-700"
    : "border-emerald-200 bg-emerald-50 text-emerald-800";
  const parts = [
    `Tìm thấy ${run.foundCount ?? 0}`,
    `Đơn mới ${run.createdCount ?? 0}`,
    `Bỏ qua ${run.skippedCount ?? 0}`,
    `Lỗi ${run.failedCount ?? 0}`,
  ];
  if (run.pendingCount > 0) parts.push(`Còn chờ ${run.pendingCount}`);

  if (compact) {
    return <span className="text-xs tabular-nums text-slate-600">{parts.join(" · ")}</span>;
  }
  return (
    <div className={`rounded-lg border px-3 py-2 text-xs ${tone}`} role="status">
      <span className="font-semibold">{RUN_STATUS[run.status]?.label || run.status}: </span>
      <span className="tabular-nums">{parts.join(" · ")}</span>
      {run.error?.message && <span className="block mt-0.5">{run.error.message}</span>}
    </div>
  );
}
