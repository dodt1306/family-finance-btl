package com.familyfinance.ledger;

import com.familyfinance.dto.OrderDTO;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.OrderService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 006 US1 / T014: đơn được trả đủ bằng tiền tháng đã chốt bị khóa, không gỡ / chuyển được. */
class OrderLockIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    OrderService orderService;

    @Autowired
    TransactionService tx;

    private static final String OCT = "2026-10";
    private static final LocalDate OCT_DAY = LocalDate.of(2026, 10, 3);

    private UUID fam;
    private UUID debt;
    private Integer a;
    private Integer b;
    private Integer c;

    /** A 300.000, B 200.000, C 500.000 gắn vào khoản nợ (số gốc ban đầu 0), trả 400.000 tháng 10. */
    private void setUpPaid400k() {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, OCT));
        debt = newLiability(fam, 0);
        a = newOrder(fam, 300_000, OCT_DAY);
        b = newOrder(fam, 200_000, OCT_DAY);
        c = newOrder(fam, 500_000, OCT_DAY);
        liabilityService.attachMultiple(debt, List.of(a));
        liabilityService.attachMultiple(debt, List.of(b));
        liabilityService.attachMultiple(debt, List.of(c));
        liabilityService.pay(debt, payRequest(fam, cash, 400_000, OCT));
    }

    private Map<Integer, OrderDTO> orders() {
        return orderService.getAll().stream().collect(Collectors.toMap(OrderDTO::getId, Function.identity()));
    }

    private void reopen(String month) {
        jdbc.update("UPDATE accounting_periods SET status = 'OPEN' WHERE family_id = ? AND month = ?", fam, month);
    }

    @Test
    void monthNotClosed_paidOrdersStayEditable() {
        setUpPaid400k();

        assertThat(orders().get(a).getLocked()).isFalse();
        liabilityService.detachMultiple(List.of(a));
        liabilityService.attachMultiple(debt, List.of(a));
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void closedMonth_fullyPaidOrderLocked_detachRejected() {
        setUpPaid400k();
        markClosed(fam, OCT);
        long before = remaining(debt);

        assertThat(errorCode(() -> liabilityService.detachMultiple(List.of(a)))).isEqualTo("ORDER_LOCKED");
        assertThat(remaining(debt)).isEqualTo(before);

        // C chưa được trả: gỡ bình thường.
        liabilityService.detachMultiple(List.of(c));
        assertThat(jdbc.queryForObject("SELECT liabilities_id FROM orders WHERE id = ?", UUID.class, c)).isNull();
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void batchWithLockedOrder_rejectedAtomically() {
        setUpPaid400k();
        markClosed(fam, OCT);

        assertThat(errorCode(() -> liabilityService.detachMultiple(List.of(c, a)))).isEqualTo("ORDER_LOCKED");
        assertThat(jdbc.queryForObject("SELECT liabilities_id FROM orders WHERE id = ?", UUID.class, c)).isEqualTo(debt);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void reopenedMonth_unlocks() {
        setUpPaid400k();
        markClosed(fam, OCT);
        assertThat(orders().get(a).getLocked()).isTrue();

        reopen(OCT);
        assertThat(orders().get(a).getLocked()).isFalse();
        liabilityService.detachMultiple(List.of(a));
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void getAll_exposesSettlementFields() {
        setUpPaid400k();
        Integer loose = newOrder(fam, 99_000, OCT_DAY);
        markClosed(fam, OCT);

        Map<Integer, OrderDTO> o = orders();
        assertThat(o.get(a).getLocked()).isTrue();
        assertThat(o.get(a).getLockedMonth()).isEqualTo(OCT);
        assertThat(o.get(a).getSettledAmount()).isEqualTo(300_000L);
        assertThat(o.get(a).getLiabilityName()).isNotBlank();
        assertThat(o.get(b).getLocked()).isFalse();
        assertThat(o.get(b).getSettledAmount()).isEqualTo(100_000L);
        assertThat(o.get(b).getLockedMonth()).isNull();
        assertThat(o.get(c).getSettledAmount()).isZero();
        assertThat(o.get(loose).getLocked()).isFalse();
        assertThat(o.get(loose).getSettledAmount()).isNull();
        assertThat(o.get(loose).getLiabilityName()).isNull();
    }
}
