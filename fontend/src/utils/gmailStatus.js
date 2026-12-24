// 009: nhãn trạng thái liên kết Gmail và thông báo kết quả khi quay về từ Google.

/** Khóa StatusBadge cho displayStatus của liên kết (bảng màu GMAIL_* trong StatusBadge). */
export function badgeStatus(displayStatus) {
  return `GMAIL_${displayStatus || "ACTIVE"}`;
}

/** Nhãn kiểu lượt đồng bộ. */
export const TRIGGER_LABEL = {
  INITIAL: "Lần đầu",
  AUTO: "Tự động",
  MANUAL: "Thủ công",
  RETRY: "Thử lại",
};

/** Nhãn + màu trạng thái lượt đồng bộ. */
export const RUN_STATUS = {
  RUNNING: { label: "Đang chạy", cls: "bg-indigo-50 text-indigo-700" },
  SUCCESS: { label: "Thành công", cls: "bg-emerald-50 text-emerald-700" },
  PARTIAL: { label: "Còn dở", cls: "bg-amber-50 text-amber-700" },
  FAILED: { label: "Lỗi", cls: "bg-rose-50 text-rose-700" },
  CANCELLED: { label: "Đã dừng", cls: "bg-slate-100 text-slate-600" },
};

/** Nhãn kết quả xử lý một email trong lượt. */
export const OUTCOME_LABEL = {
  ORDER_CREATED: { label: "Đã tạo đơn", cls: "text-emerald-700" },
  DUPLICATE: { label: "Đã có, bỏ qua", cls: "text-slate-500" },
  FAILED: { label: "Lỗi", cls: "text-rose-700" },
  DEFERRED: { label: "Hoãn lại", cls: "text-amber-700" },
};

/**
 * Thông báo sau khi Google trả người dùng về (ui-navigation §2). Trả { type, message } cho useToast().show.
 * email: địa chỉ của liên kết vừa tạo / kết nối lại (lấy theo linkId); cardEmail: thẻ đang kết nối lại.
 */
export function oauthResultToast(result, { email, cardEmail } = {}) {
  const addr = email || "Gmail";
  switch (result) {
    case "CONNECTED":
      return { type: "success", message: `Đã liên kết ${addr}. Đang đồng bộ lần đầu…` };
    case "RECONNECTED":
      return { type: "success", message: `Đã kết nối lại ${addr}.` };
    case "CANCELLED":
      return { type: "info", message: "Chưa liên kết: bạn đã hủy thao tác." };
    case "MISSING_SCOPE":
      return {
        type: "error",
        message: "Chưa liên kết: cần cho phép quyền đọc email. Hãy thử lại và đánh dấu ô 'Xem email'.",
      };
    case "OWNED_BY_OTHER_FAMILY":
      return { type: "error", message: "Hộp thư này đang được liên kết với một gia đình khác." };
    case "EMAIL_MISMATCH":
      return {
        type: "error",
        message: `Bạn đã chọn tài khoản Google khác. Hãy chọn đúng ${cardEmail || "hộp thư của thẻ"} để kết nối lại.`,
      };
    case "INVALID_STATE":
      return { type: "error", message: "Phiên liên kết đã hết hạn. Vui lòng thử lại." };
    case "NOT_CONFIGURED":
      return { type: "error", message: "Máy chủ chưa cấu hình kết nối Google." };
    case "ERROR":
      return { type: "error", message: "Không liên kết được Gmail. Vui lòng thử lại sau." };
    default:
      return null;
  }
}
