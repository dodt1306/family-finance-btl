// Diễn giải lỗi nghiệp vụ từ backend ({ code, message }) thành câu hiển thị cho người dùng.
const HINTS = {
  PERIOD_CLOSED: "Tháng này đã chốt. Hãy dùng chức năng \"Điều chỉnh\" để ghi sửa sai vào tháng đang mở.",
  TX_VERSION_CONFLICT: "Giao dịch vừa được người khác thay đổi. Hãy tải lại trang rồi thử lại.",
  MONTH_ALREADY_CLOSED: "Tháng này đã được chốt.",
  PREV_MONTH_NOT_CLOSED: "Phải chốt tháng trước đó trước.",
  REOPEN_NOT_LATEST: "Chỉ mở lại được tháng chốt gần nhất.",
  REASON_REQUIRED: "Vui lòng nhập lý do.",
  ADJUST_TARGET_OPEN: "Tháng của giao dịch chưa chốt: hãy sửa hoặc xóa trực tiếp.",
  ADJUSTMENT_NOT_FOUND: "Điều chỉnh này đã được hoàn tác hoặc không còn hiệu lực. Hãy tải lại trang.",
  LIABILITY_OVERPAID: "Số tiền vượt số nợ còn lại (hoặc gỡ đơn sẽ làm số nợ âm).",
  LIABILITY_NOT_FOUND: "Khoản nợ không tồn tại.",
  LEDGER_MISSING: "Dữ liệu chưa được chuyển đổi sang sổ cái. Liên hệ người quản trị để chạy script chuyển đổi.",
  LIABILITY_READONLY: "Số nợ được tính từ lịch sử, không sửa trực tiếp được.",
  ORDER_ATTACHED: "Đơn đang gắn khoản nợ: hãy gỡ đơn trước khi xóa.",
  ORDER_ALREADY_ATTACHED: "Đơn này đã gắn một khoản nợ khác.",
  // 006: đơn Shopee đã thanh toán trong tháng đã chốt
  ORDER_LOCKED: "Đơn đã thanh toán trong tháng đã chốt, không thể gỡ hoặc chuyển khoản nợ.",
  // 004: khoản vay có lịch
  LOAN_TERMS_INVALID: "Thông tin khoản vay không hợp lệ: ngày đến hạn phải sau ngày vay, ngày trả 1–31, lãi suất từ 0 đến dưới 100%.",
  LOAN_TERMS_EXISTS: "Khoản nợ đã có thông tin khoản vay, hoặc số hợp đồng đã được khai báo.",
  LOAN_NOT_FOUND: "Khoản nợ này chưa có thông tin khoản vay (lịch trả).",
  ADJUSTMENT_CONFIRM_REQUIRED: "Dư nợ khai báo khác dư nợ hệ thống: cần xác nhận điều chỉnh kèm lý do.",
  INSTALLMENT_INVALID: "Kỳ trả nợ không tồn tại hoặc đã trả đủ.",
  LOAN_PAYMENT_INVALID: "Khoản trả không khớp với khoản vay.",
  // 005: thu chi cố định và gợi ý
  RECURRING_NOT_FOUND: "Mục cố định không tồn tại hoặc đã bị xóa.",
  RECURRING_INVALID_PATTERN: "Số tiền chưa hợp lệ: số tiền phải lớn hơn 0, chu kỳ có từ 2 đến 12 tháng.",
  RECURRING_INVALID_TARGET: "Thiếu hoặc sai tài khoản / quỹ / khoản nợ cho loại mục này.",
  RECURRING_LOAN_NOT_ALLOWED: "Khoản vay ngân hàng có lịch trả nợ đã có gợi ý riêng ở màn hình Quản lý nợ, không tạo mục cố định được.",
  RECURRING_VERSION_CONFLICT: "Mục này vừa được thay đổi ở nơi khác. Hãy tải lại rồi thử lại.",
  SUGGESTION_NOT_AVAILABLE: "Gợi ý này không còn (chưa tới ngày gợi ý, mục đã tạm dừng hoặc đã lưu trữ).",
  SUGGESTION_ALREADY_HANDLED: "Gợi ý này đã được xử lý (có thể trên thiết bị khác). Hãy tải lại.",
  SUGGESTION_INVALID_TARGET_MONTH: "Chỉ ghi được vào tháng của gợi ý, hoặc tháng hiện tại khi tháng đó đã khóa.",
  SUGGESTION_UNSKIP_EXPIRED: "Tháng của gợi ý đã qua, không hoàn tác bỏ qua được nữa.",
  NEGATIVE_BALANCE: "Tài khoản không đủ số dư cho khoản này.",
  // 008: dashboard biểu đồ
  ANALYTICS_RANGE_INVALID: "Khoảng thời gian không hợp lệ: tháng bắt đầu không được sau tháng kết thúc; theo tháng tối đa 36 tháng, theo quý / năm tối đa 10 năm.",
  ANALYTICS_INVALID_COMBINATION: "Các chỉ số / cách nhóm này không đi cùng nhau được.",
  ANALYTICS_UNKNOWN_METRIC: "Biểu đồ này chưa được hỗ trợ.",
  ANALYTICS_BATCH_TOO_LARGE: "Trang có quá nhiều biểu đồ cho một lần tải.",
  ANALYTICS_QUERY_FAILED: "Không tính được số liệu của biểu đồ này. Hãy thử lại.",
  DASHBOARD_CONFIG_CONFLICT: "Cấu hình vừa được thành viên khác lưu.",
  DASHBOARD_CONFIG_INVALID: "Cấu hình dashboard không hợp lệ.",
  DASHBOARD_REVISION_NOT_FOUND: "Phiên bản này không còn trong lịch sử.",
  // 007: tài khoản, quỹ, khoản vay
  ACCOUNT_NAME_DUPLICATE: "Tên này đã được dùng cho một tài khoản đang mở khác.",
  ACCOUNT_TYPE_LOCKED: "Tài khoản đã có giao dịch nên không đổi được loại.",
  ACCOUNT_VERSION_CONFLICT: "Tài khoản vừa được thay đổi ở nơi khác. Hãy tải lại rồi thử lại.",
  ACCOUNT_BALANCE_NOT_ZERO: "Chỉ đóng được tài khoản có số dư 0. Hãy chuyển hết tiền sang tài khoản khác trước.",
  ACCOUNT_HAS_OPEN_FUNDS: "Tài khoản còn quỹ đang mở: hãy đóng các quỹ trước.",
  ACCOUNT_IN_USE: "Tài khoản đang được khoản thu chi cố định dùng: hãy đổi tài khoản của các khoản đó trước.",
  ACCOUNT_HAS_HISTORY: "Tài khoản đã có giao dịch nên không xóa được; bạn có thể đóng tài khoản.",
  ACCOUNT_CLOSED: "Tài khoản đã đóng: hãy mở lại tài khoản trước khi ghi giao dịch.",
  ACCOUNT_NOT_SAVINGS: "Chỉ tài khoản tiết kiệm mới có thao tác này.",
  ACCOUNT_NOT_FOUND: "Tài khoản không tồn tại.",
  AMOUNT_INVALID: "Số tiền không hợp lệ.",
  SAME_ACCOUNT: "Tài khoản nguồn và đích phải khác nhau.",
  FUND_LOCKED: "Quỹ đang khóa: không ghi hoặc sửa khoản chi gắn quỹ này. Mở khóa quỹ nếu cần.",
  FUND_CLOSED: "Quỹ đã đóng.",
  FUND_NAME_DUPLICATE: "Đã có quỹ cùng tên trong tài khoản này.",
  FUND_VERSION_CONFLICT: "Quỹ vừa được thay đổi ở nơi khác. Hãy tải lại rồi thử lại.",
  FUND_BALANCE_NOT_ZERO: "Chỉ đóng được quỹ có số dư 0. Hãy chuyển số dư sang quỹ khác trước.",
  FUND_IN_USE: "Quỹ đang được khoản thu chi cố định dùng.",
  FUND_INSUFFICIENT: "Nguồn không đủ tiền.",
  FUND_ACCOUNT_MISMATCH: "Các quỹ phải cùng một tài khoản chứa.",
  FUND_BATCH_REVERSED: "Lần phân bổ này đã được hủy trước đó.",
  FUND_NOT_FOUND: "Quỹ không tồn tại.",
  SAME_FUND: "Nguồn và đích phải khác nhau.",
  LIABILITY_VERSION_CONFLICT: "Khoản nợ vừa được thay đổi ở nơi khác. Hãy tải lại rồi thử lại.",
  // 009: Gmail, tự động hóa đơn hàng
  AUTO_CONFIG_LIABILITY_INACTIVE: "Hãy chọn khoản nợ đang hoạt động trong Cài đặt → Tự động hóa đơn hàng.",
  GMAIL_NOT_CONFIGURED: "Máy chủ chưa cấu hình kết nối Google.",
  GMAIL_RETURN_ORIGIN_NOT_ALLOWED: "Không thể liên kết Gmail từ địa chỉ này. Hãy mở ứng dụng bằng địa chỉ thường dùng.",
  GMAIL_LINK_NOT_FOUND: "Liên kết Gmail không còn tồn tại. Hãy tải lại trang.",
  GMAIL_LINK_NEEDS_RECONNECT: "Liên kết Gmail cần được kết nối lại trước.",
  GMAIL_SYNC_RUNNING: "Hộp thư đang được đồng bộ, hãy thử lại sau ít phút.",
  GMAIL_MESSAGE_NOT_FAILED: "Email này đã được xử lý. Hãy tải lại danh sách.",
  // 010: đăng nhập, gia đình, lời mời (contracts/api.md §F)
  AUTH_REQUIRED: "Vui lòng đăng nhập.",
  AUTH_SESSION_EXPIRED: "Phiên đăng nhập đã hết hạn.",
  AUTH_SESSION_REVOKED: "Phiên đăng nhập đã kết thúc trên thiết bị này.",
  AUTH_001: "Tên đăng nhập/email hoặc mật khẩu không đúng.",
  AUTH_003: "Tên đăng nhập đã được sử dụng.",
  AUTH_EMAIL_TAKEN: "Email đã được sử dụng.",
  AUTH_007: "Mật khẩu hiện tại không đúng.",
  AUTH_CURRENT_PASSWORD_REQUIRED: "Nhập mật khẩu hiện tại để đổi email.",
  PASSWORD_TOO_WEAK: "Mật khẩu chưa đủ mạnh: ít nhất 8 ký tự, có chữ và số, khác tên đăng nhập.",
  FAMILY_JOIN_REQUIRES_INVITATION: "Chỉ tham gia gia đình được bằng lời mời.",
  FAMILY_REQUIRED: "Bạn chưa thuộc gia đình nào.",
  FAMILY_ADMIN_REQUIRED: "Chỉ Quản trị gia đình làm được thao tác này.",
  FAMILY_ALREADY_MEMBER: "Bạn đang thuộc một gia đình khác.",
  FAMILY_ALREADY_IN_THIS_FAMILY: "Bạn đã là thành viên của gia đình này.",
  FAMILY_MEMBER_NOT_FOUND: "Thành viên không còn trong gia đình. Hãy tải lại.",
  FAMILY_LAST_ADMIN: "Gia đình cần ít nhất một Quản trị: hãy chỉ định người khác trước.",
  FAMILY_LAST_MEMBER_HAS_DATA: "Bạn là thành viên cuối và gia đình đã có dữ liệu tài chính, nên không thể rời.",
  FAMILY_CANNOT_REMOVE_SELF: "Dùng \"Rời gia đình\" để tự rời.",
  INVITATION_INVALID_FORMAT: "Mã mời gồm 8 ký tự.",
  INVITATION_NOT_FOUND: "Không tìm thấy lời mời. Hãy xin Quản trị lời mời mới.",
  INVITATION_USED: "Lời mời đã được dùng. Hãy xin Quản trị lời mời mới.",
  INVITATION_REVOKED: "Lời mời đã bị thu hồi. Hãy xin Quản trị lời mời mới.",
  INVITATION_EXPIRED: "Lời mời đã hết hạn. Hãy xin Quản trị lời mời mới.",
  INVITATION_LIMIT_REACHED: "Đã có 20 lời mời đang chờ: hãy thu hồi bớt.",
  RESET_TOKEN_NOT_FOUND: "Liên kết không hợp lệ.",
  RESET_TOKEN_EXPIRED: "Liên kết đã hết hạn.",
  RESET_TOKEN_USED: "Liên kết đã được dùng.",
  RESET_TOKEN_SUPERSEDED: "Đã có liên kết mới hơn: hãy dùng liên kết trong thư gần nhất.",
  // 011: hoàn trả tạm ứng theo từng giao dịch
  ADVANCE_ACCOUNT_NOT_FOUND: "Không tìm thấy tài khoản tạm ứng này.",
  ADVANCE_ITEM_NOT_FOUND: "Khoản tạm ứng không còn tồn tại. Hãy tải lại.",
  ADVANCE_ITEM_INVALID: "Có khoản không thuộc tài khoản tạm ứng này. Hãy tải lại.",
  ADVANCE_ITEM_CHANGED: "Một số khoản vừa được người khác hoàn trả. Danh sách đã được tải lại.",
  ADVANCE_ITEM_OVERPAID: "Số tiền hoàn vượt số còn lại của khoản. Hãy tải lại.",
  ADVANCE_REPAY_INSUFFICIENT: "Tài khoản nguồn không đủ số dư.",
  ADVANCE_REPAY_SOURCE_INVALID: "Chỉ hoàn trả được từ tài khoản chi tiêu đang mở.",
  ADVANCE_REPAY_IMMUTABLE: "Lần hoàn trả này đã gắn với các khoản tạm ứng; hãy hủy rồi hoàn trả lại.",
  ADVANCE_REPAY_AMOUNT_MISMATCH: "Không ghi được lần hoàn trả. Hãy tải lại rồi thử lại.",
  ADVANCE_REPAY_INVALID: "Không ghi được lần hoàn trả. Hãy tải lại rồi thử lại.",
  ADVANCE_ALLOCATION_EXISTS: "Không ghi được lần hoàn trả. Hãy tải lại rồi thử lại.",
  INTERNAL_ERROR: "Có lỗi xảy ra, vui lòng thử lại.",
};

// 010: lỗi khóa tạm thời — thông báo kèm số phút còn lại từ data.retryAfterSeconds.
const LOCK_MESSAGES = {
  AUTH_LOCKED: (m) => `Tạm khóa đăng nhập. Thử lại sau ${m} phút.`,
  INVITATION_ATTEMPTS_LOCKED: (m) => `Nhập sai mã quá nhiều lần, thử lại sau ${m} phút.`,
  AUTH_RATE_LIMITED: () => "Thao tác quá nhanh, thử lại sau ít phút.",
};

/** Lỗi do người khác vừa sửa cùng dữ liệu (007 FR-008): trang nên tải lại. */
export function isVersionConflict(err) {
  return !!err?.code && err.code.endsWith("_VERSION_CONFLICT");
}

/**
 * 007 FR-035a: hiện cảnh báo quỹ âm nếu response của thao tác ghi có warnings (ở chính response
 * hoặc trong giao dịch con: transaction / principalTransaction / interestTransaction).
 */
export function notifyFundWarnings(res, toast) {
  if (!res || !toast) return;
  const all = [res, res.transaction, res.principalTransaction, res.interestTransaction]
    .filter(Boolean)
    .flatMap((r) => (Array.isArray(r.warnings) ? r.warnings : []));
  const seen = new Set();
  for (const w of all) {
    if (w.code !== "FUND_NEGATIVE" || seen.has(w.fundId)) continue;
    seen.add(w.fundId);
    const bal = new Intl.NumberFormat("vi-VN").format(w.balance ?? 0);
    toast.warning?.(`Quỹ "${w.fundName || ""}" đang âm ${bal} đ sau khoản chi này.`);
  }
}

/** Đổi lỗi API thành câu tiếng Việt cho người dùng. */
export function describeApiError(err) {
  if (!err) return null;
  if (err.code === "NETWORK_ERROR") return "Không kết nối được máy chủ, kiểm tra mạng rồi thử lại.";
  if (err.code && LOCK_MESSAGES[err.code]) {
    const seconds = Number(err.data?.retryAfterSeconds) || 0;
    return LOCK_MESSAGES[err.code](Math.max(1, Math.ceil(seconds / 60)));
  }
  // 010 FR-039: không hiện chi tiết kỹ thuật của lỗi máy chủ.
  if (err.code === "INTERNAL_ERROR" || (err.status >= 500 && !err.code)) return HINTS.INTERNAL_ERROR;
  const hint = err.code && HINTS[err.code];
  const message = err.message && err.message !== "Request failed" ? err.message : null;
  if (hint && message && !message.includes(hint)) return `${message} — ${hint}`;
  return hint || message || "Có lỗi xảy ra, vui lòng thử lại.";
}
