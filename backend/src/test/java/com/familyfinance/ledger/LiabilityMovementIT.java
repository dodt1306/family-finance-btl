package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Order;
import com.familyfinance.dto.LiabilityHistoryDTO;
import com.familyfinance.dto.MonthDetailResponse;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.service.MonthDetailService;
import com.familyfinance.dto.OrderDTO;
import com.familyfinance.repository.OrderRepo;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthSummaryService;
import com.familyfinance.service.OrderService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 003 US3 / T027: gắn / gỡ đơn ghi biến động chỉ-ghi-thêm; lịch sử khoản nợ. */
class LiabilityMovementIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService tx;

    @Autowired
    MonthSummaryService summary;

    @Autowired
    OrderService orderService;

    @Autowired
    OrderRepo orderRepo;

    @Autowired
    MonthDetailService monthDetail;

    private static final LocalDate APR = LocalDate.of(2026, 4, 9);

    private int movements(UUID debt, String kind) {
        return jdbc.queryForObject("SELECT count(*) FROM liability_movements WHERE liability_id = ? AND kind = ?",
                Integer.class, debt, kind);
    }

    private UUID liabilityOf(Integer orderId) {
        return jdbc.queryForObject("SELECT liabilities_id FROM orders WHERE id = ?", UUID.class, orderId);
    }

    @Test
    void attachAndDetach_recordMovements_withoutTouchingMoney() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, M));
        MonthSummaryDTO before = summary.summary(fam, "2026-04");
        UUID debt = newLiability(fam, 1_000_000);
        Integer o1 = newOrder(fam, 300_000, APR);
        Integer o2 = newOrder(fam, 200_000, APR);

        liabilityService.attachMultiple(debt, List.of(o1, o2));
        assertThat(movements(debt, "ORDER_ATTACH")).isEqualTo(2);
        assertThat(remaining(debt)).isEqualTo(1_500_000);

        liabilityService.detachMultiple(List.of(o2));
        assertThat(movements(debt, "ORDER_DETACH")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM liability_movements d JOIN liability_movements a ON a.id = d.reverses_movement_id "
                        + "WHERE d.liability_id = ? AND d.kind = 'ORDER_DETACH' AND a.order_id = ?",
                Integer.class, debt, o2)).isEqualTo(1);
        assertThat(liabilityOf(o2)).isNull();
        assertThat(remaining(debt)).isEqualTo(1_300_000);

        // Không phải tiền: số dư và tổng tháng không đổi
        assertThat(balance(cash)).isEqualTo(1_000_000);
        assertThat(summary.summary(fam, "2026-04")).isEqualTo(before);
        assertLiabilitiesReconciled(fam);

        LiabilityHistoryDTO h = liabilityService.history(debt);
        assertThat(h.getItems()).hasSize(4);   // INITIAL + 2 ATTACH + DETACH
        assertThat(h.getRemaining()).isEqualTo(1_300_000);

        // Mua trả sau phát sinh tháng 04: chỉ đơn còn gắn (300.000, 1 đơn); không đổi chi tiêu
        MonthDetailResponse.Summary april = monthDetail.getDetail(fam, "2026-04").getSummary();
        assertThat(april.getCreditPurchases()).isEqualTo(300_000);
        assertThat(april.getCreditPurchaseCount()).isEqualTo(1);
        assertThat(april.getExpense()).isEqualTo(before.expense());
    }

    @Test
    void detachThatMakesDebtNegative_isRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, M));
        UUID debt = newLiability(fam, 300_000);
        Integer order = newOrder(fam, 200_000, APR);
        liabilityService.attachMultiple(debt, List.of(order));              // gốc 500.000
        liabilityService.pay(debt, payRequest(fam, cash, 400_000, M));      // còn 100.000

        assertThatThrownBy(() -> liabilityService.detachMultiple(List.of(order)))
                .hasStackTraceContaining("LIABILITY_OVERPAID");
        assertThat(liabilityOf(order)).isEqualTo(debt);
        assertThat(movements(debt, "ORDER_DETACH")).isZero();
        assertThat(remaining(debt)).isEqualTo(100_000);
    }

    @Test
    void guards_alreadyAttached_otherFamily_deleteAttachedOrder_immutable() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID debtA = newLiability(fam, 1_000_000);
        UUID debtB = newLiability(fam, 1_000_000);
        Integer order = newOrder(fam, 100_000, APR);
        liabilityService.attachMultiple(debtA, List.of(order));

        // Mã lỗi nằm ở BusinessException.code, không nằm trong thông điệp (009 T097: trước đây so chuỗi stack trace nên
        // fail vì thông điệp là "Order … đã có liability").
        assertThatThrownBy(() -> liabilityService.attachMultiple(debtB, List.of(order)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("ORDER_ALREADY_ATTACHED");

        UUID other = newFamily();
        UUID foreignDebt = newLiability(other, 1_000_000);
        Integer mine = newOrder(fam, 50_000, APR);
        assertThatThrownBy(() -> liabilityService.attachMultiple(foreignDebt, List.of(mine)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("TX_FAMILY_MISMATCH");

        String code = orderRepo.findById(order).map(Order::getOrderId).orElseThrow();
        assertThatThrownBy(() -> orderService.delete(code))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("ORDER_ATTACHED");

        assertThatThrownBy(() -> jdbc.update("UPDATE liability_movements SET amount = 1 WHERE liability_id = ?", debtA))
                .hasStackTraceContaining("LEDGER_IMMUTABLE");
    }

    /** T044 / T045: tạo đơn không gắn nợ được; danh sách đơn chỉ của gia đình mình. */
    @Test
    void createOrderCannotLinkDebt_andOrdersAreFamilyScoped() {
        UUID other = newFamily();
        UUID otherDebt = newLiability(other, 1_000_000);
        Integer otherOrder = newOrder(other, 100_000, APR);
        jdbc.update("UPDATE orders SET liabilities_id = ? WHERE id = ?", otherDebt, otherOrder);

        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID debt = newLiability(fam, 1_000_000);

        OrderDTO dto = new OrderDTO();
        dto.setOrderId("OD-T044-" + UUID.randomUUID().toString().substring(0, 6));
        dto.setTotalPayment(250_000L);
        dto.setLiabilitiesId(debt);
        dto.setId(otherOrder);                      // id client gửi bị bỏ qua: không ghi đè đơn của gia đình khác
        OrderDTO created = orderService.create(dto);

        assertThat(created.getLiabilitiesId()).isNull();
        assertThat(created.getId()).isNotEqualTo(otherOrder);
        assertThat(movements(debt, "ORDER_ATTACH")).isZero();
        assertThat(remaining(debt)).isEqualTo(1_000_000);
        assertThat(liabilityOf(otherOrder)).isEqualTo(otherDebt);

        assertThat(orderService.getAll()).extracting(OrderDTO::getId)
                .contains(created.getId())
                .doesNotContain(otherOrder);
    }

    @Test
    void autoAttachFromEmail_isRecordedAsSystem() {
        UUID fam = newFamily();
        UUID debt = newLiability(fam, 1_000_000);
        Integer orderId = newOrder(fam, 300_000, APR);
        SecurityContextHolder.clearContext();

        Order order = orderRepo.findById(orderId).orElseThrow();
        liabilityService.autoAttach(order, debt);

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM liability_movements WHERE liability_id = ? AND kind = 'ORDER_ATTACH' "
                        + "AND source = 'AUTO_EMAIL' AND created_by IS NULL",
                Integer.class, debt)).isEqualTo(1);
        assertThat(remaining(debt)).isEqualTo(1_300_000);
        assertLiabilitiesReconciled(fam);
    }
}
