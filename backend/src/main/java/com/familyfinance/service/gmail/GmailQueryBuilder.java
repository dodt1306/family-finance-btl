package com.familyfinance.service.gmail;

import com.familyfinance.domain.enumtype.GmailSyncTrigger;

import java.time.Duration;
import java.time.Instant;

/**
 * 009 research R7: truy vấn Gmail cho một lượt. Tiêu chí chọn email giữ như trước 009, đặt ở một chỗ duy nhất.
 * <ul>
 *   <li>Lượt đầu, lượt thủ công, hoặc chưa từng liệt kê: quét lại toàn bộ phạm vi lần đầu ({@code newer_than}).</li>
 *   <li>Lượt tự động: từ mốc liệt kê gần nhất lùi 2 ngày ({@code after}) để bù email đến trễ.</li>
 * </ul>
 */
public final class GmailQueryBuilder {

    public static final String BASE = "from:shopee subject:\"đã giao hàng thành công\"";
    static final Duration OVERLAP = Duration.ofDays(2);

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private GmailQueryBuilder() {
    }

    /** Câu tìm kiếm Gmail: quét đủ số ngày hoặc chỉ phần mới từ lần trước. */
    public static String build(GmailSyncTrigger trigger, Instant lastListedAt, int lookbackDays) {
        boolean fullScan = trigger == GmailSyncTrigger.INITIAL || trigger == GmailSyncTrigger.MANUAL
                || lastListedAt == null;
        if (fullScan) {
            return BASE + " newer_than:" + lookbackDays + "d";
        }
        return BASE + " after:" + lastListedAt.minus(OVERLAP).getEpochSecond();
    }
}
