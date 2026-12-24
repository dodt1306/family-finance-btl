package com.familyfinance.service.advance;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 011: trạng thái hoàn trả của các khoản tạm ứng trong MỘT tài khoản tạm ứng (data-model §4–§5).
 * Java thuần: không Spring, không I/O — nơi tính duy nhất cho cả API đọc và bước kiểm tra khi ghi.
 *
 * <ol>
 *   <li>Áp phân bổ người dùng chọn theo thứ tự ghi, chặn trần bởi số còn lại của khoản và của tiền vào
 *       (phân bổ trỏ tới khoản / tiền vào không còn hiệu lực bị bỏ).</li>
 *   <li>Phần tiền vào còn lại được tự phân bổ vào các khoản theo thứ tự cũ nhất trước (hai con trỏ).</li>
 * </ol>
 *
 * Bất biến (chứng minh ở data-model §5): Σ remaining = max(0, Σ khoản − Σ tiền vào);
 * unallocated = max(0, Σ tiền vào − Σ khoản); 0 ≤ paid ≤ amount với mọi khoản.
 */
public final class AdvanceAllocationCalculator {

    public static final String UNPAID = "UNPAID";
    public static final String PARTIAL = "PARTIAL";
    public static final String PAID = "PAID";

    public static final String SELECTED = "SELECTED";
    public static final String AUTO = "AUTO";

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private AdvanceAllocationCalculator() {
    }

    /** Khóa một khoản: TRANSACTION + transactions.id hoặc OPENING + ledger_entries.id. */
    public record ItemKey(String type, UUID id) {
        @Override
        public String toString() {
            return type + ":" + id;
        }
    }

    /** Một khoản tạm ứng (tiền ra khỏi tài khoản tạm ứng). Danh sách đầu vào đã sắp cũ nhất trước. */
    public record Item(ItemKey key, LocalDate date, OffsetDateTime createdAt, long amount) {
    }

    /** Một tiền vào tài khoản tạm ứng. Danh sách đầu vào đã sắp cũ nhất trước. */
    public record Inflow(UUID id, LocalDate date, OffsetDateTime createdAt, long amount) {
    }

    /** Phân bổ người dùng chọn đang hiệu lực, khóa khoản đã được ánh xạ (research R4). Đã sắp theo thứ tự ghi. */
    public record Selected(UUID inflowId, ItemKey item, long amount) {
    }

    /** Tình trạng một khoản ứng: tổng, đã trả, còn lại. */
    public record ItemState(long amount, long paid, long remaining, String status) {
    }

    /** Số tiền một lần hoàn trả dành cho một khoản ứng. */
    public record Allocation(UUID inflowId, ItemKey item, long amount, String kind) {
    }

    /** Kết quả phân bổ và số tiền chưa gắn vào khoản nào. */
    public record Result(Map<ItemKey, ItemState> items, List<Allocation> allocations, long unallocated) {

        public long remaining(ItemKey key) {
            ItemState s = items.get(key);
            return s == null ? 0 : s.remaining();
        }

        public long totalAdvanced() {
            return items.values().stream().mapToLong(ItemState::amount).sum();
        }

        public long totalRepaid() {
            return items.values().stream().mapToLong(ItemState::paid).sum();
        }

        public long totalRemaining() {
            return items.values().stream().mapToLong(ItemState::remaining).sum();
        }
    }

    /** Phân bổ tiền hoàn trả: khoản người dùng chọn trước, phần còn lại tự chia. */
    public static Result compute(List<Item> items, List<Inflow> inflows, List<Selected> selected) {
        Map<ItemKey, Long> cap = new LinkedHashMap<>();
        for (Item i : items) {
            cap.put(i.key(), i.amount());
        }
        Map<UUID, Long> res = new LinkedHashMap<>();
        for (Inflow f : inflows) {
            res.put(f.id(), f.amount());
        }

        List<Allocation> allocations = new ArrayList<>();

        // Bước 2: phân bổ chọn có chặn trần.
        for (Selected s : selected) {
            Long c = cap.get(s.item());
            Long r = res.get(s.inflowId());
            if (c == null || r == null || s.amount() <= 0) {
                continue;
            }
            long x = Math.min(s.amount(), Math.min(c, r));
            if (x <= 0) {
                continue;
            }
            cap.put(s.item(), c - x);
            res.put(s.inflowId(), r - x);
            allocations.add(new Allocation(s.inflowId(), s.item(), x, SELECTED));
        }

        // Bước 4: phần còn lại tự phân bổ cũ nhất trước (hai con trỏ).
        int ii = 0;
        int fi = 0;
        long itemLeft = items.isEmpty() ? 0 : cap.get(items.get(0).key());
        long inflowLeft = inflows.isEmpty() ? 0 : res.get(inflows.get(0).id());
        while (ii < items.size() && fi < inflows.size()) {
            if (itemLeft == 0) {
                ii++;
                itemLeft = ii < items.size() ? cap.get(items.get(ii).key()) : 0;
                continue;
            }
            if (inflowLeft == 0) {
                fi++;
                inflowLeft = fi < inflows.size() ? res.get(inflows.get(fi).id()) : 0;
                continue;
            }
            long x = Math.min(itemLeft, inflowLeft);
            ItemKey key = items.get(ii).key();
            UUID inflowId = inflows.get(fi).id();
            allocations.add(new Allocation(inflowId, key, x, AUTO));
            cap.put(key, cap.get(key) - x);
            res.put(inflowId, res.get(inflowId) - x);
            itemLeft -= x;
            inflowLeft -= x;
        }

        Map<ItemKey, ItemState> states = new LinkedHashMap<>();
        for (Item i : items) {
            long remaining = cap.get(i.key());
            long paid = i.amount() - remaining;
            String status = paid == 0 ? UNPAID : (remaining == 0 ? PAID : PARTIAL);
            states.put(i.key(), new ItemState(i.amount(), paid, remaining, status));
        }
        long unallocated = res.values().stream().mapToLong(Long::longValue).sum();
        return new Result(Collections.unmodifiableMap(states), List.copyOf(allocations), unallocated);
    }

    /** Tổng phân bổ (chọn + tự động) của từng tiền vào — dùng cho §B.4 ("lần hoàn này trả cho khoản nào"). */
    public static Map<UUID, List<Allocation>> byInflow(Result result) {
        Map<UUID, List<Allocation>> out = new HashMap<>();
        for (Allocation a : result.allocations()) {
            out.computeIfAbsent(a.inflowId(), k -> new ArrayList<>()).add(a);
        }
        return out;
    }
}
