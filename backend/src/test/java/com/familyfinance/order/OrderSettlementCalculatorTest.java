package com.familyfinance.order;

import com.familyfinance.dto.OrderSettlement;
import com.familyfinance.service.order.OrderSettlementCalculator;
import com.familyfinance.service.order.OrderSettlementCalculator.Attachment;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Thuật toán phân bổ tiền trả nợ cho đơn (spec 006 FR-001, data-model §2). Không cần Spring/DB. */
class OrderSettlementCalculatorTest {

    private static final UUID DEBT = UUID.randomUUID();
    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 10, 1, 8, 0, 0, 0, ZoneOffset.UTC);

    /** A 300.000, B 200.000, C 500.000 — gắn theo thứ tự đó. */
    private static List<Attachment> abc() {
        return List.of(
                new Attachment(1, UUID.randomUUID(), 300_000, T0),
                new Attachment(2, UUID.randomUUID(), 200_000, T0.plusMinutes(1)),
                new Attachment(3, UUID.randomUUID(), 500_000, T0.plusMinutes(2)));
    }

    private static TreeMap<String, Long> paid(Object... monthAmount) {
        TreeMap<String, Long> m = new TreeMap<>();
        for (int i = 0; i < monthAmount.length; i += 2) {
            m.put((String) monthAmount[i], ((Number) monthAmount[i + 1]).longValue());
        }
        return m;
    }

    private static Map<Integer, OrderSettlement> run(long base, List<Attachment> queue, TreeMap<String, Long> paid) {
        Map<Integer, OrderSettlement> map = new java.util.HashMap<>();
        for (OrderSettlement s : OrderSettlementCalculator.allocate(DEBT, base, queue, paid)) {
            map.put(s.orderId(), s);
        }
        return map;
    }

    @Test
    void specExample_onlyFullyCoveredOldestOrderLocks() {
        Map<Integer, OrderSettlement> r = run(0, abc(), paid("2026-10", 400_000));

        assertThat(r.get(1).locked()).isTrue();
        assertThat(r.get(1).lockedMonth()).isEqualTo("2026-10");
        assertThat(r.get(1).settledAmount()).isEqualTo(300_000);
        assertThat(r.get(2).locked()).isFalse();
        assertThat(r.get(2).settledAmount()).isEqualTo(100_000);
        assertThat(r.get(2).lockedMonth()).isNull();
        assertThat(r.get(3).locked()).isFalse();
        assertThat(r.get(3).settledAmount()).isZero();
    }

    @Test
    void noPayments_nothingLocked() {
        Map<Integer, OrderSettlement> r = run(0, abc(), paid());
        assertThat(r.values()).noneMatch(OrderSettlement::locked);
        assertThat(r.values()).allMatch(s -> s.settledAmount() == 0);
    }

    @Test
    void basePrincipalIsPaidFirst() {
        Map<Integer, OrderSettlement> r = run(100_000, abc(), paid("2026-10", 350_000));
        assertThat(r.get(1).locked()).isFalse();
        assertThat(r.get(1).settledAmount()).isEqualTo(250_000);
    }

    @Test
    void paymentsAcrossMonths_lockMonthIsWhenCoverageReached() {
        Map<Integer, OrderSettlement> r = run(0, abc(), paid("2026-10", 300_000, "2026-11", 200_000));
        assertThat(r.get(1).lockedMonth()).isEqualTo("2026-10");
        assertThat(r.get(2).lockedMonth()).isEqualTo("2026-11");
        assertThat(r.get(3).locked()).isFalse();
    }

    @Test
    void reversalInLaterClosedMonth_unlocksNewestCoveredOrder() {
        Map<Integer, OrderSettlement> r = run(0, abc(), paid("2026-10", 500_000, "2026-11", -200_000));
        assertThat(r.get(1).locked()).isTrue();
        assertThat(r.get(1).lockedMonth()).isEqualTo("2026-10");
        assertThat(r.get(2).locked()).isFalse();
        assertThat(r.get(2).settledAmount()).isZero();
    }

    @Test
    void reversalThenRepaid_lockMonthIsWhenCoverageBecameContinuous() {
        Map<Integer, OrderSettlement> r = run(0, abc(),
                paid("2026-10", 500_000, "2026-11", -200_000, "2026-12", 200_000));
        assertThat(r.get(1).lockedMonth()).isEqualTo("2026-10");
        assertThat(r.get(2).locked()).isTrue();
        assertThat(r.get(2).lockedMonth()).isEqualTo("2026-12");
    }

    @Test
    void lockedOrdersAlwaysFormPrefixOfQueue() {
        java.util.Random rnd = new java.util.Random(42);
        for (int run = 0; run < 200; run++) {
            List<Attachment> queue = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                queue.add(new Attachment(i, UUID.randomUUID(), 1 + rnd.nextInt(500_000), T0.plusMinutes(i)));
            }
            TreeMap<String, Long> p = new TreeMap<>();
            for (int m = 1; m <= 4; m++) {
                p.put("2026-0" + m, (long) rnd.nextInt(800_000) - 100_000);
            }
            List<OrderSettlement> out = OrderSettlementCalculator.allocate(DEBT, rnd.nextInt(200_000), queue, p);
            boolean seenOpen = false;
            for (OrderSettlement s : out) {
                if (!s.locked()) {
                    seenOpen = true;
                } else {
                    assertThat(seenOpen).as("đơn khóa đứng sau đơn mở, run %d", run).isFalse();
                }
                assertThat(s.settledAmount()).isBetween(0L, s.attachedAmount());
            }
        }
    }
}
