import { useEffect, useState } from "react";
import SidePanel from "@/components/SidePanel";
import { dashboardConfigApi } from "@/api/api";
import { describeApiError } from "@/utils/apiErrors";

const ACTION_LABEL = { SAVE: null, RESTORE: "Khôi phục", RESET_DEFAULT: "Về mặc định" };

/**
 * 008 FR-032: lịch sử cấu hình — 20 phiên bản gần nhất (người lưu, thời điểm, tóm tắt). "Xem trước" hiển thị tạm
 * một phiên bản (không lưu); "Khôi phục" (có xác nhận) lưu nội dung cũ thành phiên bản mới.
 */
export default function RevisionHistoryPanel({ currentVersion, saving, onPreview, onRestore, onClose }) {
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(null);

  useEffect(() => {
    dashboardConfigApi.revisions(20).then(setItems).catch((e) => setError(describeApiError(e)));
  }, [currentVersion]);

  const preview = async (v) => {
    setBusy(v);
    try {
      const r = await dashboardConfigApi.revision(v);
      onPreview(r.content);
    } catch (e) {
      setError(describeApiError(e));
    } finally {
      setBusy(null);
    }
  };

  return (
    <SidePanel open title="Lịch sử cấu hình" onClose={onClose}>
      {error && <p role="alert" className="mb-2 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</p>}
      {!items && !error && <div className="h-24 animate-pulse rounded-lg bg-slate-200" />}
      {items && items.length === 0 && (
        <p className="text-sm text-slate-500">Gia đình chưa lưu cấu hình nào — đang dùng cấu hình mặc định.</p>
      )}
      <ol className="space-y-2">
        {(items || []).map((r) => (
          <li key={r.version} className="rounded-lg border border-slate-200 bg-white p-3 text-sm">
            <div className="flex items-center justify-between gap-2">
              <span className="font-semibold text-slate-800">
                Phiên bản {r.version}{r.version === currentVersion ? " (hiện tại)" : ""}
              </span>
              {ACTION_LABEL[r.action] && (
                <span className="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-600">
                  {ACTION_LABEL[r.action]}{r.restoredFromVersion ? ` từ bản ${r.restoredFromVersion}` : ""}
                </span>
              )}
            </div>
            <p className="mt-0.5 text-xs text-slate-500">
              {r.createdBy?.name || "?"} · {new Date(r.createdAt).toLocaleString("vi-VN")}
            </p>
            <p className="mt-1 text-slate-700">{r.summary}</p>
            {r.version !== currentVersion && (
              <div className="mt-2 flex gap-2">
                <button type="button" disabled={busy === r.version} onClick={() => preview(r.version)}
                  className="rounded border border-slate-300 bg-white px-2 py-1 text-xs hover:bg-slate-50">Xem trước</button>
                <button type="button" disabled={saving}
                  onClick={() => { if (window.confirm(`Khôi phục phiên bản ${r.version} cho cả gia đình? Bản hiện tại vẫn còn trong lịch sử.`)) onRestore(r.version); }}
                  className="rounded bg-indigo-600 px-2 py-1 text-xs text-white hover:bg-indigo-700 disabled:opacity-50">Khôi phục</button>
              </div>
            )}
          </li>
        ))}
      </ol>
    </SidePanel>
  );
}
