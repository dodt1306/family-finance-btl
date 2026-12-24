import Modal from "@/components/Modal";
import { refName } from "@/utils/userRef";

/**
 * 008 FR-031: thành viên khác đã lưu sau khi bạn bắt đầu chỉnh. Không ghi đè lặng lẽ — người dùng chọn
 * "Ghi đè bằng bản của tôi" hoặc "Bỏ thay đổi của tôi và lấy bản mới". Đóng hộp thoại (✕ / Esc): giữ bản nháp để chỉnh tiếp.
 */
export default function ConflictDialog({ conflict, saving, onResolve }) {
  if (!conflict) return null;
  const s = conflict.server || {};
  const who = refName(s.updatedBy, "Một thành viên khác") || "Một thành viên khác";
  const when = s.updatedAt ? new Date(s.updatedAt).toLocaleString("vi-VN") : "";
  return (
    <Modal open title="Cấu hình vừa được người khác lưu" onClose={() => onResolve("dismiss")} maxWidth="sm:max-w-md">
      <div className="space-y-4 text-sm">
        <p className="text-slate-700">
          <b>{who}</b> đã lưu phiên bản {s.version}{when ? ` lúc ${when}` : ""}, sau khi bạn bắt đầu chỉnh. Bạn muốn giữ bản nào?
        </p>
        <div className="flex flex-col gap-2 sm:flex-row sm:justify-end">
          <button type="button" disabled={saving} onClick={() => onResolve("discard")}
            className="rounded-lg border border-slate-300 bg-white px-3 py-2 hover:bg-slate-50">
            Bỏ thay đổi của tôi và lấy bản mới
          </button>
          <button type="button" disabled={saving} onClick={() => onResolve("overwrite")}
            className="rounded-lg bg-rose-600 px-3 py-2 font-medium text-white hover:bg-rose-700 disabled:opacity-60">
            {saving ? "Đang lưu…" : "Ghi đè bằng bản của tôi"}
          </button>
        </div>
      </div>
    </Modal>
  );
}
