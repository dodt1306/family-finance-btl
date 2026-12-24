package com.familyfinance.domain.enumtype;

/**
 * 009 research R4, R9 / data-model §9: mã lý do lỗi của email, liên kết hoặc lượt đồng bộ, kèm câu tiếng Việt
 * hiển thị cho người dùng (FR-025). Chi tiết kỹ thuật chỉ ghi log.
 */
public enum GmailReasonCode {
    // Lỗi của một email
    EMAIL_FETCH_FAILED("Không tải được nội dung email"),
    EMAIL_BODY_EMPTY("Email không có nội dung đọc được"),
    EXTRACT_FAILED("Không đọc được thông tin đơn hàng trong email"),
    EXTRACT_INCOMPLETE("Email thiếu mã đơn hoặc tổng tiền"),
    AI_RATE_LIMITED("Dịch vụ đọc email đang quá tải, sẽ thử lại sau"),
    AI_UNAVAILABLE("Dịch vụ đọc email tạm thời không phản hồi"),
    ORDER_SAVE_FAILED("Không lưu được đơn hàng"),

    // Lỗi của liên kết / lượt
    GOOGLE_ACCESS_REVOKED("Quyền truy cập Gmail đã bị thu hồi hoặc hết hiệu lực"),
    GOOGLE_SCOPE_MISSING("Thiếu quyền đọc email"),
    GOOGLE_REFRESH_MISSING("Liên kết cũ cần kết nối lại một lần"),
    GOOGLE_UNAVAILABLE("Google tạm thời không phản hồi"),
    GOOGLE_RATE_LIMITED("Google đang giới hạn số lần truy cập"),
    NETWORK_ERROR("Lỗi mạng khi kết nối Google"),
    BACKLOG_REMAINING("Còn email chờ xử lý, sẽ tiếp tục ngay"),
    LEASE_LOST("Lượt bị dừng vì liên kết đã thay đổi"),
    /** Lỗi không lường trước trong lượt (chi tiết trong log); xử lý như lỗi tạm thời. */
    SYNC_ERROR("Lỗi không xác định khi đồng bộ, sẽ thử lại ở lượt sau");

    public final String message;

    /** Gắn thông báo tiếng Việt cho mã lý do. */
    GmailReasonCode(String message) {
        this.message = message;
    }

    /** Đọc mã lưu trong DB; mã lạ / null trả null. */
    public static GmailReasonCode parse(String code) {
        if (code == null) {
            return null;
        }
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
