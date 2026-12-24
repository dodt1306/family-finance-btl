package com.familyfinance.domain.enumtype;

/**
 * 009 research R11: trạng thái hiển thị của liên kết Gmail, tính ở server (không lưu). "Tạm dừng" và
 * "Đang đồng bộ" chồng lên trạng thái sức khỏe {@link GmailLinkStatus}.
 */
public enum GmailDisplayStatus {
    NEEDS_RECONNECT("Cần kết nối lại"),
    INITIAL_SYNCING("Đang đồng bộ lần đầu"),
    SYNCING("Đang đồng bộ"),
    PAUSED("Tạm dừng"),
    TEMP_ERROR("Lỗi tạm thời"),
    ACTIVE("Đang hoạt động");

    public final String label;

    /** Gắn nhãn tiếng Việt cho trạng thái. */
    GmailDisplayStatus(String label) {
        this.label = label;
    }

    /**
     * Thứ tự ưu tiên: cần kết nối lại → đang chạy → tạm dừng → lỗi tạm thời → chưa đồng bộ lần đầu → hoạt động.
     */
    public static GmailDisplayStatus resolve(GmailLinkStatus status, boolean paused, boolean running) {
        if (status == GmailLinkStatus.NEEDS_RECONNECT) {
            return NEEDS_RECONNECT;
        }
        if (running) {
            return status == GmailLinkStatus.INITIAL_SYNC ? INITIAL_SYNCING : SYNCING;
        }
        if (paused) {
            return PAUSED;
        }
        if (status == GmailLinkStatus.TEMP_ERROR) {
            return TEMP_ERROR;
        }
        if (status == GmailLinkStatus.INITIAL_SYNC) {
            return INITIAL_SYNCING;
        }
        return ACTIVE;
    }
}
