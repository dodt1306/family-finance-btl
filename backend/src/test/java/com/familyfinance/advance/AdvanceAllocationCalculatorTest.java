package com.familyfinance.advance;

import com.familyfinance.service.advance.AdvanceAllocationCalculator;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Allocation;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Inflow;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Item;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.ItemKey;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.ItemState;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Result;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Selected;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.familyfinance.service.advance.AdvanceAllocationCalculator.AUTO;
import static com.familyfinance.service.advance.AdvanceAllocationCalculator.PAID;
import static com.familyfinance.service.advance.AdvanceAllocationCalculator.PARTIAL;
import static com.familyfinance.service.advance.AdvanceAllocationCalculator.SELECTED;
import static com.familyfinance.service.advance.AdvanceAllocationCalculator.UNPAID;
import static org.assertj.core.api.Assertions.assertThat;

/** 011 T011: bất biến FR-003 / FR-004, thứ tự cũ nhất trước, chặn trần, tiền chưa gắn (data-model §4–§5). */
class AdvanceAllocationCalculatorTest {

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 12, 1, 8, 0, 0, 0, ZoneOffset.UTC);

    private static Item item(String name, int day, long amount) {
        return new Item(key(name), LocalDate.of(2026, 12, day), T0.plusDays(day), amount);
    }

    private static ItemKey key(String name) {
        return new ItemKey("TRANSACTION", UUID.nameUUIDFromBytes(name.getBytes()));
    }

    private static Inflow inflow(String name, int day, long amount) {
        return new Inflow(UUID.nameUUIDFromBytes(name.getBytes()), LocalDate.of(2026, 12, day), T0.plusDays(day), amount);
    }

    private static Selected sel(Inflow f, String item, long amount) {
        return new Selected(f.id(), key(item), amount);
    }

    private static final List<Item> K = List.of(item("K1", 10, 200_000), item("K2", 12, 350_000), item("K3", 15, 500_000));

    private static ItemState st(Result r, String name) {
        return r.items().get(key(name));
    }

    @Test
    void noInflow_allUnpaid() {
        Result r = AdvanceAllocationCalculator.compute(K, List.of(), List.of());
        assertThat(r.items().values()).allMatch(s -> s.status().equals(UNPAID) && s.remaining() == s.amount());
        assertThat(r.unallocated()).isZero();
        assertThat(r.totalRemaining()).isEqualTo(1_050_000);
    }

    @Test
    void unselectedInflow_fifo() {
        Result r = AdvanceAllocationCalculator.compute(K, List.of(inflow("R", 20, 400_000)), List.of());
        assertThat(st(r, "K1").status()).isEqualTo(PAID);
        assertThat(st(r, "K2")).isEqualTo(new ItemState(350_000, 200_000, 150_000, PARTIAL));
        assertThat(st(r, "K3").status()).isEqualTo(UNPAID);
        assertThat(r.allocations()).allMatch(a -> a.kind().equals(AUTO));
    }

    @Test
    void selected_onlyTouchesChosenItem() {
        Inflow r1 = inflow("R1", 20, 300_000);
        Result r = AdvanceAllocationCalculator.compute(K, List.of(r1), List.of(sel(r1, "K3", 300_000)));
        assertThat(st(r, "K3")).isEqualTo(new ItemState(500_000, 300_000, 200_000, PARTIAL));
        assertThat(st(r, "K1").status()).isEqualTo(UNPAID);
        assertThat(st(r, "K2").status()).isEqualTo(UNPAID);
        assertThat(r.allocations()).singleElement().extracting(Allocation::kind).isEqualTo(SELECTED);
    }

    @Test
    void selectedAboveShrunkItem_excessReallocatedFifo() {
        // K1 bị sửa từ 200k xuống 100k sau khi đã chọn hoàn đủ 200k (FR-023).
        List<Item> shrunk = List.of(item("K1", 10, 100_000), item("K2", 12, 350_000), item("K3", 15, 500_000));
        Inflow r1 = inflow("R1", 20, 200_000);
        Result r = AdvanceAllocationCalculator.compute(shrunk, List.of(r1), List.of(sel(r1, "K1", 200_000)));
        assertThat(st(r, "K1")).isEqualTo(new ItemState(100_000, 100_000, 0, PAID));
        assertThat(st(r, "K2").paid()).isEqualTo(100_000);
        assertThat(r.unallocated()).isZero();
    }

    @Test
    void positiveBalance_allPaid_restUnallocated() {
        Result r = AdvanceAllocationCalculator.compute(K, List.of(inflow("R", 20, 1_200_000)), List.of());
        assertThat(r.items().values()).allMatch(s -> s.status().equals(PAID));
        assertThat(r.unallocated()).isEqualTo(150_000);
    }

    @Test
    void selectedForMissingItem_ignored_moneyAutoAllocated() {
        Inflow r1 = inflow("R1", 20, 200_000);
        Result r = AdvanceAllocationCalculator.compute(K, List.of(r1), List.of(sel(r1, "GONE", 200_000)));
        assertThat(st(r, "K1").status()).isEqualTo(PAID);
        assertThat(r.allocations()).allMatch(a -> a.kind().equals(AUTO));
    }

    @Test
    void newSelectedWithinRemaining_reducesOnlyThatItem() {
        Inflow old = inflow("OLD", 18, 250_000);
        Result before = AdvanceAllocationCalculator.compute(K, List.of(old), List.of());
        long remK3 = before.remaining(key("K3"));
        Inflow n = inflow("NEW", 21, 400_000);
        Result after = AdvanceAllocationCalculator.compute(K, List.of(old, n), List.of(sel(n, "K3", 400_000)));
        assertThat(after.remaining(key("K3"))).isEqualTo(remK3 - 400_000);
        assertThat(after.remaining(key("K1"))).isEqualTo(before.remaining(key("K1")));
        assertThat(after.remaining(key("K2"))).isEqualTo(before.remaining(key("K2")));
        assertThat(after.unallocated()).isZero();
    }

    @Test
    void randomized_invariantsHold() {
        Random rnd = new Random(20261121L);
        for (int round = 0; round < 200; round++) {
            List<Item> items = new ArrayList<>();
            int ni = rnd.nextInt(8);
            for (int i = 0; i < ni; i++) {
                items.add(item("I" + round + "-" + i, 1 + i, 1 + rnd.nextInt(1_000_000)));
            }
            List<Inflow> inflows = new ArrayList<>();
            int nf = rnd.nextInt(6);
            for (int j = 0; j < nf; j++) {
                inflows.add(inflow("F" + round + "-" + j, 1 + j, 1 + rnd.nextInt(1_200_000)));
            }
            List<Selected> selected = new ArrayList<>();
            for (int k = 0; k < rnd.nextInt(10) && !items.isEmpty() && !inflows.isEmpty(); k++) {
                Inflow f = inflows.get(rnd.nextInt(inflows.size()));
                Item it = items.get(rnd.nextInt(items.size()));
                // Đôi khi trỏ tới khoản không còn tồn tại.
                ItemKey target = rnd.nextInt(10) == 0 ? key("missing" + k) : it.key();
                selected.add(new Selected(f.id(), target, 1 + rnd.nextInt(1_500_000)));
            }

            Result r = AdvanceAllocationCalculator.compute(items, inflows, selected);
            long sumO = items.stream().mapToLong(Item::amount).sum();
            long sumI = inflows.stream().mapToLong(Inflow::amount).sum();

            assertThat(r.totalRemaining()).as("round %d Σ remaining", round).isEqualTo(Math.max(0, sumO - sumI));
            assertThat(r.unallocated()).as("round %d unallocated", round).isEqualTo(Math.max(0, sumI - sumO));
            assertThat(r.items().values()).as("round %d 0 ≤ paid ≤ amount", round)
                    .allMatch(s -> s.paid() >= 0 && s.paid() <= s.amount() && s.paid() + s.remaining() == s.amount());
            long allocated = r.allocations().stream().mapToLong(Allocation::amount).sum();
            assertThat(allocated + r.unallocated()).as("round %d tiền vào được bảo toàn", round).isEqualTo(sumI);
        }
    }
}
