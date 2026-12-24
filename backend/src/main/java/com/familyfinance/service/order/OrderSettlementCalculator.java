package com.familyfinance.service.order;

import com.familyfinance.dto.OrderSettlement;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.UUID;

/**
 * Phân bổ tiền trả nợ của các tháng đã chốt vào các đơn đang gắn một khoản nợ (spec 006 FR-001,
 * data-model §2). Lớp thuần, không phụ thuộc Spring.
 * <ul>
 *   <li>Tiền trả trừ vào số gốc không đến từ đơn ({@code basePrincipal}) trước.</li>
 *   <li>Sau đó trừ lần lượt vào đơn theo thứ tự lần gắn hiện hành, đơn gắn sớm nhất trước.</li>
 *   <li>Đơn được trả đủ thì khóa; tháng khóa là tháng sớm nhất mà từ đó trở đi tiền trả cộng dồn
 *       luôn đủ cho đơn (bút toán đảo ở tháng sau có thể làm tụt rồi đủ lại).</li>
 * </ul>
 * Tập đơn khóa luôn là tiền tố của hàng đợi.
 */
public final class OrderSettlementCalculator {

    /** Một lần gắn đơn chưa bị đảo. */
    public record Attachment(Integer orderId, UUID movementId, long amount, OffsetDateTime attachedAt) {
    }

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private OrderSettlementCalculator() {
    }

    /**
     * @param queue       các lần gắn hiện hành, ĐÃ sắp theo (attachedAt, movementId) tăng dần
     * @param paidByMonth tiền trả có dấu theo tháng — chỉ các tháng đã chốt
     */
    public static List<OrderSettlement> allocate(UUID liabilityId, long basePrincipal,
                                                 List<Attachment> queue, SortedMap<String, Long> paidByMonth) {
        int n = paidByMonth.size();
        String[] months = new String[n];
        long[] cum = new long[n];
        int k = 0;
        long running = 0;
        for (Map.Entry<String, Long> e : paidByMonth.entrySet()) {
            running += e.getValue() == null ? 0 : e.getValue();
            months[k] = e.getKey();
            cum[k] = running;
            k++;
        }
        long paidAll = running;

        // sufMin[k] = min(cum[k..n-1]); không giảm theo k.
        long[] sufMin = new long[n];
        for (int i = n - 1; i >= 0; i--) {
            sufMin[i] = (i == n - 1) ? cum[i] : Math.min(cum[i], sufMin[i + 1]);
        }

        List<OrderSettlement> out = new ArrayList<>(queue.size());
        long needBefore = basePrincipal;
        int monthPtr = 0;
        for (Attachment a : queue) {
            long need = needBefore + a.amount();
            long settled = Math.max(0, Math.min(a.amount(), paidAll - needBefore));
            boolean locked = n > 0 && paidAll >= need;
            String lockedMonth = null;
            if (locked) {
                // need tăng dần theo hàng đợi, sufMin không giảm → con trỏ chỉ tiến.
                while (monthPtr < n && sufMin[monthPtr] < need) {
                    monthPtr++;
                }
                lockedMonth = months[monthPtr];
            }
            out.add(new OrderSettlement(a.orderId(), liabilityId, a.amount(), a.attachedAt(),
                    settled, locked, lockedMonth));
            needBefore = need;
        }
        return out;
    }
}
