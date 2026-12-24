import { AlertTriangle, RefreshCw } from "lucide-react";

/** Lỗi tải dữ liệu, có nút "Thử lại" (007 US6). */
export default function ErrorState({ message, onRetry }) {
  return (
    <div role="alert" className="flex flex-col gap-3 rounded-2xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800 sm:flex-row sm:items-center">
      <AlertTriangle className="h-5 w-5 shrink-0" aria-hidden="true" />
      <p className="flex-1">{message || "Không tải được dữ liệu."}</p>
      {onRetry && (
        <button type="button" onClick={onRetry}
          className="inline-flex items-center justify-center gap-1.5 rounded-lg bg-white px-3 py-1.5 font-medium text-rose-700 ring-1 ring-rose-200 hover:bg-rose-100">
          <RefreshCw className="h-4 w-4" aria-hidden="true" /> Thử lại
        </button>
      )}
    </div>
  );
}
