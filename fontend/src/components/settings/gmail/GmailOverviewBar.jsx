import { AlertTriangle, Clock, Mail, Package2, Plus, RefreshCw } from "lucide-react";
import { StatCard } from "@/components/manage";
import { relativeTime } from "@/utils/text";

/**
 * 009 T055: dải tổng quan mục Kết nối Gmail + nút "Liên kết Gmail" / "Đồng bộ tất cả".
 * "Email lỗi" = mọi email FAILED; dòng phụ "n cần bạn xử lý" = đã tự xử lý đủ 3 lần (research R9).
 */
export default function GmailOverviewBar({ overview, onConnect, onSyncAll, syncingAll }) {
  const failed = overview?.failedEmails ?? 0;
  const exhausted = overview?.actionRequired?.exhaustedEmails ?? 0;
  const failedTone = exhausted > 0 ? "danger" : failed > 0 ? "warning" : "neutral";

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-end gap-2">
        {onSyncAll && (overview?.linkCount ?? 0) > 0 && (
          <button type="button" onClick={onSyncAll} disabled={syncingAll}
            className="btn btn-sm inline-flex items-center gap-1.5 border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 disabled:opacity-60">
            <RefreshCw className={`h-4 w-4 ${syncingAll ? "animate-spin" : ""}`} aria-hidden="true" /> Đồng bộ tất cả
          </button>
        )}
        {overview?.configured !== false && (
          <button type="button" onClick={onConnect} className="btn btn-sm btn-primary inline-flex items-center gap-1.5">
            <Plus className="h-4 w-4" aria-hidden="true" /> Liên kết Gmail
          </button>
        )}
      </div>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard icon={Mail} label="Gmail đã liên kết" value={overview?.linkCount ?? 0} tone="brand" />
        <StatCard icon={Clock} label="Đồng bộ gần nhất" value={overview?.lastSyncAt ? relativeTime(overview.lastSyncAt) : "Chưa có"} />
        <StatCard icon={Package2} label="Đơn từ email (30 ngày)" value={overview?.ordersFromEmail30d ?? 0} tone="positive" />
        <StatCard icon={AlertTriangle} label="Email lỗi" value={failed} tone={failedTone}
          hint={exhausted > 0 ? `${exhausted} cần bạn xử lý` : failed > 0 ? "Đang chờ tự thử lại" : undefined}
          info="Email có đơn hàng nhưng chưa đọc được. Hệ thống tự thử tối đa 3 lần; sau đó cần bạn thử lại hoặc bỏ qua." />
      </div>
    </div>
  );
}
