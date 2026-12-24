package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.AccountCreateRequest;
import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.dto.advance.AdvanceItemDTO;
import com.familyfinance.dto.advance.AdvanceItemsDTO;
import com.familyfinance.dto.advance.AdvanceRepayRequest;
import com.familyfinance.dto.advance.ItemRepaymentsDTO;
import com.familyfinance.dto.advance.MonthRepaymentsDTO;
import com.familyfinance.dto.advance.RepayLine;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.TransactionService;
import com.familyfinance.service.advance.AdvanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 011 T018 / T027: hoàn trả tạm ứng theo từng giao dịch. Bộ D (quickstart): K1 200k (ngày 10), K2 350k (ngày 12),
 * K3 500k (ngày 15) chi qua tài khoản tạm ứng T; tài khoản chi tiêu C có 2.000.000.
 */
class AdvanceRepayIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    AdvanceService advances;

    @Autowired
    AccountService accountService;

    private static final LocalDate REPAY_DATE = LocalDate.parse(M + "-20");

    private UUID fam;
    private UUID cash;
    private UUID adv;
    private TransactionResponse k1;
    private TransactionResponse k2;
    private TransactionResponse k3;

    @BeforeEach
    void setupSetD() {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        cash = newAccount(fam, "CASH", "Chi tiêu chung");
        adv = newAccount(fam, "ADVANCE", "Bách Phong");
        tx.save(TxFactory.income(cash, 2_000_000, M));
        k1 = tx.save(onDay(TxFactory.expense(adv, 200_000, M), 10, "Đi chợ"));
        k2 = tx.save(onDay(TxFactory.expense(adv, 350_000, M), 12, "Tiền điện"));
        k3 = tx.save(onDay(TxFactory.expense(adv, 500_000, M), 15, "Mua thuốc"));
    }

    private static TransactionRequest onDay(TransactionRequest r, int day, String note) {
        r.setDate(LocalDate.parse(r.getClosingMonth() + "-" + (day < 10 ? "0" + day : day)));
        r.setNote(note);
        return r;
    }

    private static RepayLine line(TransactionResponse item, long amount) {
        return new RepayLine("TRANSACTION", item.getId(), amount);
    }

    private AdvanceRepayRequest repay(UUID from, LocalDate date, RepayLine... lines) {
        AdvanceRepayRequest r = new AdvanceRepayRequest();
        r.setRequestId(UUID.randomUUID().toString());
        r.setFromAccountId(from);
        r.setDate(date);
        r.setLines(List.of(lines));
        return r;
    }

    private AdvanceItemDTO item(TransactionResponse t) {
        return advances.items(adv, "ALL").getItems().stream()
                .filter(i -> i.getItemId().equals(t.getId())).findFirst().orElseThrow();
    }

    private long monthAdvanceRepay() {
        return jdbc.queryForObject("SELECT advance_repay FROM fn_month_flow(?, ?, ?)", Long.class, fam, M, M);
    }

    private static String code(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof BusinessException b) {
                return b.getCode();
            }
        }
        return com.familyfinance.common.StoredProcedureErrors.code(t).orElse(null);
    }

    /* ======================= US1 ======================= */

    @Test
    void repay_selectedItems_marksPaidAndPostsOneTransfer() {
        long flowBefore = monthAdvanceRepay();

        AdvanceItemsDTO r = tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000), line(k3, 500_000)));

        assertThat(r.getTransaction().getAmount()).isEqualTo(700_000);
        assertThat(r.getTransaction().getClosingMonth()).isEqualTo(M);
        assertThat(balance(adv)).isEqualTo(-350_000);
        assertThat(balance(cash)).isEqualTo(1_300_000);
        assertThat(item(k1).getStatus()).isEqualTo("PAID");
        assertThat(item(k3).getStatus()).isEqualTo("PAID");
        assertThat(item(k2).getStatus()).isEqualTo("UNPAID");
        assertThat(r.getItems()).extracting(AdvanceItemDTO::getItemId).containsExactly(k2.getId());
        assertThat(r.getSummary().getTotalRemaining()).isEqualTo(350_000);
        assertThat(monthAdvanceRepay() - flowBefore).isEqualTo(700_000);
        Integer transfers = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE account_to = ? AND status = 'ACTIVE'", Integer.class, adv);
        assertThat(transfers).isEqualTo(1);
        assertReconciled(fam);
    }

    @Test
    void repay_partial() {
        tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k3, 300_000)));

        AdvanceItemDTO s = item(k3);
        assertThat(s.getStatus()).isEqualTo("PARTIAL");
        assertThat(s.getPaid()).isEqualTo(300_000);
        assertThat(s.getRemaining()).isEqualTo(200_000);
        assertThat(advances.items(adv, "OPEN").getItems()).extracting(AdvanceItemDTO::getItemId)
                .containsExactly(k1.getId(), k2.getId(), k3.getId());
    }

    @Test
    void repay_lineAboveRemaining_rejected() {
        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k3, 600_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_ITEM_CHANGED"));
        Integer transfers = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE account_to = ? AND status = 'ACTIVE'", Integer.class, adv);
        assertThat(transfers).isZero();
        assertThat(balance(adv)).isEqualTo(-1_050_000);
    }

    @Test
    void repay_insufficientSource() {
        UUID small = newAccount(fam, "CASH", "Ví nhỏ");
        tx.save(TxFactory.income(small, 100_000, M));

        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv, repay(small, REPAY_DATE, line(k1, 200_000))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("ADVANCE_REPAY_INSUFFICIENT");
                    assertThat(e.getDetails()).isEqualTo(Map.of("maxAmount", 100_000L));
                });
        assertThat(balance(small)).isEqualTo(100_000);
    }

    @Test
    void repay_sourceMustBeSpendable() {
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv, repay(fund, REPAY_DATE, line(k1, 200_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_REPAY_SOURCE_INVALID"));
        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv, repay(adv, REPAY_DATE, line(k1, 200_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_REPAY_SOURCE_INVALID"));
    }

    @Test
    void repay_closedMonth() {
        markClosed(fam, M);
        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("PERIOD_CLOSED"));
    }

    @Test
    void repay_sameRequestIdTwice_onlyOneTransaction() {
        AdvanceRepayRequest req = repay(cash, REPAY_DATE, line(k1, 200_000));
        AdvanceItemsDTO first = tx.recordAdvanceRepay(adv, req);
        AdvanceItemsDTO second = tx.recordAdvanceRepay(adv, req);

        assertThat(second.getTransaction().getId()).isEqualTo(first.getTransaction().getId());
        Integer transfers = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE account_to = ? AND status = 'ACTIVE'", Integer.class, adv);
        assertThat(transfers).isEqualTo(1);
        assertThat(balance(adv)).isEqualTo(-850_000);
    }

    @Test
    void repay_duplicateItemLine_rejected() {
        assertThatThrownBy(() -> tx.recordAdvanceRepay(adv,
                repay(cash, REPAY_DATE, line(k1, 100_000), line(k1, 100_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("VALIDATION_ERROR"));
    }

    @Test
    void repay_otherFamilyAccount() {
        UUID otherFam = newFamily();
        UUID otherAdv = newAccount(otherFam, "ADVANCE", "Khác");
        assertThatThrownBy(() -> advances.items(otherAdv, "OPEN"))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_ACCOUNT_NOT_FOUND"));
        assertThatThrownBy(() -> tx.recordAdvanceRepay(otherAdv, repay(cash, REPAY_DATE, line(k1, 200_000))))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_ACCOUNT_NOT_FOUND"));
    }

    @Test
    void deleteRepay_restoresItems() {
        AdvanceItemsDTO r = tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000), line(k3, 500_000)));
        tx.delete(r.getTransaction().getId(), null);

        assertThat(item(k1).getStatus()).isEqualTo("UNPAID");
        assertThat(item(k3).getStatus()).isEqualTo("UNPAID");
        assertThat(balance(adv)).isEqualTo(-1_050_000);
    }

    @Test
    void editRepayAmount_rejected_noteEditAllowed() {
        AdvanceItemsDTO r = tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000)));
        TransactionResponse saved = tx.toResponse(tx.reload(r.getTransaction().getId()));

        TransactionRequest bigger = TxFactory.edit(saved, 300_000);
        assertThatThrownBy(() -> tx.save(bigger))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_REPAY_IMMUTABLE"));

        TransactionRequest noteOnly = TxFactory.edit(saved, 200_000);
        noteOnly.setNote("Trả tiền chợ");
        noteOnly.setDate(saved.getDate());
        assertThat(tx.save(noteOnly).getNote()).isEqualTo("Trả tiền chợ");
        assertThat(item(k1).getStatus()).isEqualTo("PAID");
    }

    @Test
    void adjustReplaceRepay_rejected_voidAllowed() {
        String next = java.time.YearMonth.parse(M).plusMonths(1).toString();
        AdvanceItemsDTO r = tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000)));
        UUID repayId = r.getTransaction().getId();
        markClosed(fam, M);

        AdjustRequest replace = new AdjustRequest();
        replace.setReason("Sai số tiền");
        replace.setClosingMonth(next);
        replace.setReplacement(TxFactory.transfer(cash, adv, 150_000, next));
        assertThatThrownBy(() -> tx.adjust(repayId, replace))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_REPAY_IMMUTABLE"));

        AdjustRequest voidOnly = new AdjustRequest();
        voidOnly.setReason("Nhập nhầm");
        voidOnly.setClosingMonth(next);
        tx.adjust(repayId, voidOnly);
        assertThat(item(k1).getStatus()).isEqualTo("UNPAID");
    }

    @Test
    void transferFromAccountsPage_autoAllocated() {
        tx.save(TxFactory.transfer(cash, adv, 100_000, M));

        AdvanceItemDTO s = item(k1);
        assertThat(s.getStatus()).isEqualTo("PARTIAL");
        assertThat(s.getPaid()).isEqualTo(100_000);
    }

    @Test
    void editItemDown_excessReallocated() {
        tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000)));
        TransactionRequest smaller = TxFactory.edit(k1, 100_000);
        smaller.setDate(k1.getDate());
        smaller.setNote(k1.getNote());
        tx.save(smaller);

        assertThat(item(k1)).extracting(AdvanceItemDTO::getAmount, AdvanceItemDTO::getPaid, AdvanceItemDTO::getStatus)
                .containsExactly(100_000L, 100_000L, "PAID");
        assertThat(item(k2).getPaid()).isEqualTo(100_000);
        AdvanceItemsDTO all = advances.items(adv, "ALL");
        assertThat(all.getSummary().getTotalRemaining()).isEqualTo(-balance(adv));
    }

    @Test
    void openingBalanceItem() {
        AccountCreateRequest req = new AccountCreateRequest();
        req.setName("Tạm ứng cũ");
        req.setType(AccountType.ADVANCE);
        req.setOpeningBalance(-300_000L);
        req.setOpeningDate(LocalDate.parse(M + "-01"));
        UUID old = accountService.create(req).getId();

        AdvanceItemDTO opening = advances.items(old, "OPEN").getItems().get(0);
        assertThat(opening.getItemType()).isEqualTo("OPENING");
        assertThat(opening.getDescription()).isEqualTo("Số dư ban đầu");
        assertThat(opening.getRemaining()).isEqualTo(300_000);

        tx.recordAdvanceRepay(old, repay(cash, REPAY_DATE, new RepayLine("OPENING", opening.getItemId(), 300_000L)));
        assertThat(advances.items(old, "OPEN").getItems()).isEmpty();
        assertThat(balance(old)).isZero();
    }

    /* ======================= US2 ======================= */

    @Test
    void items_filterAndSummary() {
        tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000), line(k3, 300_000)));

        assertThat(advances.items(adv, "OPEN").getItems()).extracting(AdvanceItemDTO::getItemId)
                .containsExactly(k2.getId(), k3.getId());
        assertThat(advances.items(adv, "PAID").getItems()).extracting(AdvanceItemDTO::getItemId)
                .containsExactly(k1.getId());
        assertThat(advances.items(adv, "ALL").getItems()).hasSize(3);
        for (String f : List.of("OPEN", "PAID", "ALL")) {
            AdvanceItemsDTO.Summary s = advances.items(adv, f).getSummary();
            assertThat(s).isEqualTo(new AdvanceItemsDTO.Summary(1_050_000, 500_000, 550_000, 0));
        }
    }

    @Test
    void itemRepayments_listsSelectedAndAuto() {
        tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000), line(k2, 350_000), line(k3, 300_000)));
        TransactionRequest t = TxFactory.transfer(cash, adv, 150_000, M);
        t.setDate(LocalDate.parse(M + "-22"));
        tx.save(t);

        ItemRepaymentsDTO r = advances.itemRepayments(adv, "TRANSACTION", k3.getId());
        assertThat(r.getItem().getStatus()).isEqualTo("PARTIAL");
        assertThat(r.getRepayments()).extracting(ItemRepaymentsDTO.Repayment::getKind, ItemRepaymentsDTO.Repayment::getAmount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("SELECTED", 300_000L),
                        org.assertj.core.groups.Tuple.tuple("AUTO", 150_000L));
        assertThat(r.getRepayments().get(0).getFromAccount().getName()).isEqualTo("Chi tiêu chung");
        assertThat(r.getRepayments().get(0).getCreatedBy()).isNotNull();

        assertThatThrownBy(() -> advances.itemRepayments(adv, "TRANSACTION", UUID.randomUUID()))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ADVANCE_ITEM_NOT_FOUND"));
    }

    @Test
    void monthRepayments_groupsByTransaction() {
        AdvanceItemsDTO r = tx.recordAdvanceRepay(adv, repay(cash, REPAY_DATE, line(k1, 200_000), line(k3, 500_000)));

        MonthRepaymentsDTO m = advances.monthRepayments(M);
        MonthRepaymentsDTO.TxAllocations a = m.getByTransaction().get(r.getTransaction().getId());
        assertThat(a.getAdvanceAccountId()).isEqualTo(adv);
        assertThat(a.getAllocations()).extracting(MonthRepaymentsDTO.Allocation::getItemId, MonthRepaymentsDTO.Allocation::getAmount)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(k1.getId(), 200_000L),
                        org.assertj.core.groups.Tuple.tuple(k3.getId(), 500_000L));
        assertThat(a.getUnallocated()).isZero();

        assertThatThrownBy(() -> advances.monthRepayments("2026-13"))
                .satisfies(e -> assertThat(code(e)).isEqualTo("MONTH_INVALID"));
    }
}
