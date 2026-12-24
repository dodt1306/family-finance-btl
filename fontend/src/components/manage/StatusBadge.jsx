const STYLES = {
  ACTIVE: { text: "Đang vay", cls: "bg-indigo-50 text-indigo-700" },
  OVERDUE: { text: "Quá hạn", cls: "bg-rose-50 text-rose-700" },
  PAID_OFF: { text: "Đã tất toán", cls: "bg-emerald-50 text-emerald-700" },
  CLOSED: { text: "Đã đóng", cls: "bg-slate-100 text-slate-600" },
  LOCKED: { text: "Đang khóa", cls: "bg-amber-50 text-amber-700" },
  DUE_SOON: { text: "Sắp đáo hạn", cls: "bg-amber-50 text-amber-700" },
  MATURED: { text: "Đã đáo hạn", cls: "bg-rose-50 text-rose-700" },
  PAST_DUE_DATE: { text: "Quá hẹn trả", cls: "bg-rose-50 text-rose-700" },
  NEGATIVE: { text: "Đang âm", cls: "bg-rose-50 text-rose-700" },
  // 009: trạng thái liên kết Gmail (displayStatus có tiền tố GMAIL_)
  GMAIL_ACTIVE: { text: "Đang hoạt động", cls: "bg-emerald-50 text-emerald-700" },
  GMAIL_SYNCING: { text: "Đang đồng bộ", cls: "bg-indigo-50 text-indigo-700" },
  GMAIL_INITIAL_SYNCING: { text: "Đang đồng bộ lần đầu", cls: "bg-indigo-50 text-indigo-700" },
  GMAIL_PAUSED: { text: "Tạm dừng", cls: "bg-slate-100 text-slate-600" },
  GMAIL_TEMP_ERROR: { text: "Lỗi tạm thời", cls: "bg-amber-50 text-amber-700" },
  GMAIL_NEEDS_RECONNECT: { text: "Cần kết nối lại", cls: "bg-rose-50 text-rose-700" },
  // 010: vai trò trong gia đình
  ADMIN: { text: "Quản trị", cls: "bg-indigo-50 text-indigo-700" },
  MEMBER: { text: "Thành viên", cls: "bg-slate-100 text-slate-600" },
  // 011: trạng thái hoàn trả của khoản tạm ứng
  ADV_UNPAID: { text: "Chưa hoàn", cls: "bg-slate-100 text-slate-600" },
  ADV_PARTIAL: { text: "Hoàn một phần", cls: "bg-amber-50 text-amber-700" },
  ADV_PAID: { text: "Đã hoàn", cls: "bg-emerald-50 text-emerald-700" },
};

/** Nhãn trạng thái tiếng Việt; text ghi đè nhãn mặc định. */
export default function StatusBadge({ status, text }) {
  const s = STYLES[status] || { text: status, cls: "bg-slate-100 text-slate-600" };
  return (
    <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[11px] font-medium whitespace-nowrap ${s.cls}`}>
      {text || s.text}
    </span>
  );
}
