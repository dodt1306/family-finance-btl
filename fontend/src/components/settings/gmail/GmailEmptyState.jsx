import { Mail, ShieldCheck } from "lucide-react";
import { EmptyState } from "@/components/manage";

const STEPS = [
  "Bấm \"Liên kết Gmail\" và chọn hộp thư nhận email Shopee.",
  "Cho phép ứng dụng xem email (chỉ đọc).",
  "Đơn Shopee đã giao sẽ tự xuất hiện ở trang Đơn hàng.",
];

const PRIVACY = [
  "Chỉ đọc email, không gửi, xóa hay sửa email nào.",
  "Chỉ xử lý email \"đã giao hàng thành công\" của Shopee.",
  "Thông tin truy cập hộp thư chỉ lưu trên máy chủ, không hiện ra giao diện.",
  "Hủy liên kết bất cứ lúc nào; các đơn đã nhập vẫn được giữ.",
];

/** 009 US1 AC1: trạng thái trống của mục Kết nối Gmail. */
export default function GmailEmptyState({ configured = true, onConnect }) {
  return (
    <EmptyState
      icon={Mail}
      title="Chưa liên kết Gmail nào"
      description="Liên kết Gmail để hệ thống tự đọc email giao hàng Shopee và tạo đơn hàng, không cần nhập tay."
      action={
        <div className="mx-auto max-w-lg space-y-4 text-left">
          <ol className="space-y-2">
            {STEPS.map((s, i) => (
              <li key={s} className="flex items-start gap-3 text-sm text-slate-700">
                <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-indigo-50 text-xs font-bold text-indigo-700">
                  {i + 1}
                </span>
                <span className="pt-0.5">{s}</span>
              </li>
            ))}
          </ol>
          <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-3">
            <p className="mb-1.5 flex items-center gap-1.5 text-sm font-semibold text-emerald-800">
              <ShieldCheck className="h-4 w-4" aria-hidden="true" /> Quyền riêng tư
            </p>
            <ul className="list-disc space-y-0.5 pl-5 text-xs text-emerald-900">
              {PRIVACY.map((p) => <li key={p}>{p}</li>)}
            </ul>
          </div>
          <div className="text-center">
            {configured ? (
              <button type="button" onClick={onConnect} className="btn btn-primary inline-flex items-center gap-2">
                <Mail className="h-4 w-4" aria-hidden="true" /> Liên kết Gmail
              </button>
            ) : (
              <p className="text-sm font-medium text-amber-700">Máy chủ chưa cấu hình kết nối Google.</p>
            )}
          </div>
        </div>
      }
    />
  );
}
