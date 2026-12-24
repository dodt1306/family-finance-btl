package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.SuggestionStatus;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.dto.AcceptSuggestionRequest;
import com.familyfinance.dto.AcceptSuggestionResultDTO;
import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.SuggestionDTO;
import com.familyfinance.dto.SuggestionDecisionRequest;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.RecurringSuggestionService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 005 US2 / T026 + US4 / T040: gợi ý, đồng ý, bỏ qua, tháng khóa, sửa / hủy / điều chỉnh giao dịch. */
class RecurringSuggestionIT extends AbstractLedgerIT {

    static final String NOV = "2026-11";
    static final String DEC = "2026-12";
    static final LocalDate DEC_5 = LocalDate.of(2026, 12, 5);

    @Autowired
    RecurringSuggestionService service;

    @Autowired
    TransactionService tx;

    private UUID fam;
    private UUID cash;

    private void setup() {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 100_000_000, NOV));
    }

    private UUID rent(String firstMonth) {
        return recurringItem(fam, "Tiền nhà", "EXPENSE", cash, null, 8_000_000, 5, firstMonth);
    }

    private static AcceptSuggestionRequest accept(UUID item, String month) {
        AcceptSuggestionRequest r = new AcceptSuggestionRequest();
        r.setRecurringItemId(item);
        r.setMonth(month);
        r.setRequestId(UUID.randomUUID().toString());
        return r;
    }

    private static SuggestionDecisionRequest decision(UUID item, String month) {
        SuggestionDecisionRequest r = new SuggestionDecisionRequest();
        r.setRecurringItemId(item);
        r.setMonth(month);
        return r;
    }

    private List<SuggestionDTO> pending(String month, LocalDate today) {
        return service.list(month, today).getItems();
    }

    private int activeRecurringTx(UUID item) {
        return jdbc.queryForObject("SELECT count(*) FROM transactions WHERE recurring_item_id = ? AND status = 'ACTIVE'",
                Integer.class, item);
    }

    private int decisions(UUID item) {
        return jdbc.queryForObject("SELECT count(*) FROM recurring_decisions WHERE recurring_item_id = ?", Integer.class, item);
    }

    private static AdjustRequest adjust(String month, TransactionRequest replacement) {
        AdjustRequest a = new AdjustRequest();
        a.setReason("Sửa sai");
        a.setClosingMonth(month);
        a.setReplacement(replacement);
        a.setRequestId(UUID.randomUUID().toString());
        return a;
    }

    @Test
    void pendingSuggestion_doesNotTouchTotals_untilAccepted() {
        setup();
        UUID item = rent(DEC);
        long expenseBefore = monthExpense(fam, DEC);

        // Trước ngày gợi ý: không có (US2-1); từ ngày gợi ý: có đúng một (US2-2).
        assertThat(pending(DEC, DEC_5.minusDays(1))).isEmpty();
        List<SuggestionDTO> list = pending(null, DEC_5);
        assertThat(list).hasSize(1);
        SuggestionDTO s = list.get(0);
        assertThat(s.getAmount()).isEqualTo(8_000_000L);
        assertThat(s.getSuggestedDate()).isEqualTo(DEC_5);
        assertThat(s.getStatus()).isEqualTo(SuggestionStatus.PENDING);
        assertThat(service.list(null, DEC_5).getTotalExpense()).isEqualTo(8_000_000L);
        assertThat(monthExpense(fam, DEC)).isEqualTo(expenseBefore);          // SC-007

        // Đồng ý (US2-3): giao dịch RECURRING, ngày gợi ý, tháng gợi ý.
        AcceptSuggestionResultDTO r = service.accept(accept(item, DEC), DEC_5.plusDays(3));
        TransactionResponse t = r.getTransaction();
        assertThat(t.getSource()).isEqualTo(TransactionSource.RECURRING);
        assertThat(t.getRecurringItemId()).isEqualTo(item);
        assertThat(t.getClosingMonth()).isEqualTo(DEC);
        assertThat(t.getDate()).isEqualTo(DEC_5);
        assertThat(t.getAmount()).isEqualTo(8_000_000L);
        assertThat(r.getSuggestion().getStatus()).isEqualTo(SuggestionStatus.ACCEPTED);
        assertThat(monthExpense(fam, DEC) - expenseBefore).isEqualTo(8_000_000L);
        assertThat(pending(DEC, DEC_5)).isEmpty();
        assertReconciled(fam);
    }

    @Test
    void accept_isIdempotent_andRejectsSecondRequest() {
        setup();
        UUID item = rent(DEC);
        AcceptSuggestionRequest req = accept(item, DEC);
        AcceptSuggestionResultDTO first = service.accept(req, DEC_5);

        // Gửi lại cùng requestId: cùng giao dịch.
        AcceptSuggestionResultDTO again = service.accept(req, DEC_5);
        assertThat(again.getTransaction().getId()).isEqualTo(first.getTransaction().getId());

        // requestId khác (thiết bị khác): bị chặn (SC-004).
        assertThat(errorCode(() -> service.accept(accept(item, DEC), DEC_5))).isEqualTo("SUGGESTION_ALREADY_HANDLED");
        assertThat(activeRecurringTx(item)).isEqualTo(1);
    }

    @Test
    void accept_withEditedAmount_keepsItemConfig() {
        setup();
        UUID item = rent(DEC);
        AcceptSuggestionRequest req = accept(item, DEC);
        req.setAmount(8_200_000L);
        req.setNote("Tiền nhà tháng 12");
        assertThat(service.accept(req, DEC_5).getTransaction().getAmount()).isEqualTo(8_200_000L);
        assertThat(jdbc.queryForObject("SELECT fixed_amount FROM recurring_items WHERE id = ?", Long.class, item))
                .isEqualTo(8_000_000L);
    }

    @Test
    void failedAccept_keepsSuggestionPending() {
        setup();
        UUID empty = newAccount(fam, "CASH", "Rỗng");
        UUID item = recurringItem(fam, "Học phí", "EXPENSE", empty, null, 5_000_000, 5, DEC);

        assertThat(errorCode(() -> service.accept(accept(item, DEC), DEC_5))).isEqualTo("NEGATIVE_BALANCE");
        assertThat(decisions(item)).isZero();
        assertThat(pending(DEC, DEC_5)).extracting(SuggestionDTO::getRecurringItemId).contains(item);
    }

    @Test
    void skip_unskip_andUnskipExpires() {
        setup();
        UUID item = rent(NOV);

        SuggestionDTO skipped = service.skip(decision(item, DEC), DEC_5);
        assertThat(skipped.getStatus()).isEqualTo(SuggestionStatus.SKIPPED);
        assertThat(activeRecurringTx(item)).isZero();
        assertThat(pending(DEC, DEC_5)).isEmpty();

        assertThat(service.unskip(decision(item, DEC), DEC_5).getStatus()).isEqualTo(SuggestionStatus.PENDING);
        assertThat(pending(DEC, DEC_5)).hasSize(1);

        // Gợi ý tháng 11 (tháng đã qua) vẫn chờ (FR-012); bỏ qua rồi không hoàn tác được nữa.
        assertThat(pending(NOV, DEC_5)).hasSize(1);
        service.skip(decision(item, NOV), DEC_5);
        assertThat(errorCode(() -> service.unskip(decision(item, NOV), DEC_5))).isEqualTo("SUGGESTION_UNSKIP_EXPIRED");
    }

    @Test
    void closedMonth_acceptIntoCurrentMonth() {
        setup();
        UUID item = rent(NOV);
        markClosed(fam, NOV);

        SuggestionDTO nov = pending(NOV, DEC_5).get(0);
        assertThat(nov.isPeriodClosed()).isTrue();

        assertThat(errorCode(() -> service.accept(accept(item, NOV), DEC_5))).isEqualTo("PERIOD_CLOSED");
        AcceptSuggestionRequest wrongTarget = accept(item, NOV);
        wrongTarget.setTargetMonth("2027-01");
        assertThat(errorCode(() -> service.accept(wrongTarget, DEC_5))).isEqualTo("SUGGESTION_INVALID_TARGET_MONTH");

        AcceptSuggestionRequest toDec = accept(item, NOV);
        toDec.setTargetMonth(DEC);
        LocalDate today = LocalDate.of(2026, 12, 9);
        TransactionResponse t = service.accept(toDec, today).getTransaction();
        assertThat(t.getClosingMonth()).isEqualTo(DEC);
        assertThat(t.getRecurringItemId()).isNull();
        assertThat(t.getDate()).isEqualTo(today);
        assertThat(pending(NOV, today)).isEmpty();

        // Gợi ý tháng 12 của cùng mục vẫn đồng ý được (research R6).
        assertThat(service.accept(accept(item, DEC), today).getTransaction().getRecurringItemId()).isEqualTo(item);
    }

    @Test
    void notAvailable_whenPausedOrBeforeDayOrFirstMonth() {
        setup();
        UUID item = rent(DEC);
        assertThat(errorCode(() -> service.accept(accept(item, DEC), DEC_5.minusDays(1))))
                .isEqualTo("SUGGESTION_NOT_AVAILABLE");
        assertThat(errorCode(() -> service.accept(accept(item, NOV), DEC_5))).isEqualTo("SUGGESTION_NOT_AVAILABLE");
        jdbc.update("UPDATE recurring_items SET active = false WHERE id = ?", item);
        assertThat(errorCode(() -> service.accept(accept(item, DEC), DEC_5))).isEqualTo("SUGGESTION_NOT_AVAILABLE");
        assertThat(pending(null, DEC_5)).isEmpty();
    }

    @Test
    void legacyRecurringTransaction_countsAsAccepted() {
        setup();
        UUID item = rent(DEC);
        TransactionRequest legacy = TxFactory.expense(cash, 8_000_000, DEC);
        legacy.setSource(TransactionSource.RECURRING);
        legacy.setRecurringItemId(item);
        tx.save(legacy);
        assertThat(pending(null, DEC_5)).isEmpty();
    }

    @Test
    void debtItem_reducesDebtOncePerMonth() {
        setup();
        UUID debt = newLiability(fam, 10_000_000);
        UUID item = UUID.randomUUID();
        jdbc.update("INSERT INTO recurring_items (id, family_id, name, type, owner_type, account_from, pattern_type, "
                        + "start_month, active, liability_id, fixed_amount, suggestion_day, first_suggestion_month) "
                        + "VALUES (?, ?, 'Trả góp', 'EXPENSE', 'FAMILY', ?, 'FIXED', ?, true, ?, 500000, 1, ?)",
                item, fam, cash, DEC, debt, DEC);
        service.accept(accept(item, DEC), DEC_5);
        assertThat(errorCode(() -> service.accept(accept(item, DEC), DEC_5))).isEqualTo("SUGGESTION_ALREADY_HANDLED");
        assertThat(remaining(debt)).isEqualTo(9_500_000);
        assertLiabilitiesReconciled(fam);
    }

    /* ================= US4 ================= */

    @Test
    void editedTransaction_staysAccepted_andConfigUnchanged() {
        setup();
        UUID item = rent(DEC);
        TransactionResponse t = service.accept(accept(item, DEC), DEC_5).getTransaction();

        // Form sửa thường gửi source MANUAL, không có recurringItemId (giống frontend).
        TransactionRequest edit = TxFactory.edit(t, 7_900_000);
        TransactionResponse edited = tx.save(edit);

        assertThat(edited.getSource()).isEqualTo(TransactionSource.RECURRING);   // FR-022: vẫn là "cố định"
        assertThat(edited.getRecurringItemId()).isEqualTo(item);
        assertThat(edited.getAmount()).isEqualTo(7_900_000L);
        assertThat(pending(DEC, DEC_5)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT fixed_amount FROM recurring_items WHERE id = ?", Long.class, item))
                .isEqualTo(8_000_000L);
    }

    @Test
    void voidedTransaction_bringsSuggestionBack_andReacceptUpdatesDecision() {
        setup();
        UUID item = rent(DEC);
        AcceptSuggestionResultDTO first = service.accept(accept(item, DEC), DEC_5);
        Integer v1 = first.getSuggestion().getDecisionVersion();

        tx.delete(first.getTransaction().getId(), null);
        List<SuggestionDTO> back = pending(DEC, DEC_5);
        assertThat(back).hasSize(1);                                          // FR-019

        AcceptSuggestionResultDTO second = service.accept(accept(item, DEC), DEC_5);
        assertThat(second.getSuggestion().getDecisionVersion()).isGreaterThan(v1);
        assertThat(jdbc.queryForObject("SELECT version FROM recurring_decisions WHERE recurring_item_id = ?",
                Integer.class, item)).isEqualTo(second.getSuggestion().getDecisionVersion());
        assertThat(decisions(item)).isEqualTo(1);
        assertThat(activeRecurringTx(item)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT transaction_id FROM recurring_decisions WHERE recurring_item_id = ?",
                UUID.class, item)).isEqualTo(second.getTransaction().getId());
    }

    @Test
    void adjustedInClosedMonth_staysAccepted_withoutReplacement_returnsPending() {
        setup();
        UUID item = rent(NOV);
        UUID item2 = recurringItem(fam, "Internet", "EXPENSE", cash, null, 300_000, 5, NOV);
        LocalDate nov20 = LocalDate.of(2026, 11, 20);
        TransactionResponse a = service.accept(accept(item, NOV), nov20).getTransaction();
        TransactionResponse b = service.accept(accept(item2, NOV), nov20).getTransaction();
        markClosed(fam, NOV);

        // Điều chỉnh có giao dịch thay thế: vẫn coi là đã ghi (research R5).
        tx.adjust(a.getId(), adjust(DEC, TxFactory.expense(cash, 7_500_000, DEC)));
        assertThat(pending(NOV, DEC_5)).extracting(SuggestionDTO::getRecurringItemId).doesNotContain(item);

        // Điều chỉnh chỉ đảo (không thay thế): gợi ý quay lại, kèm "tháng đã khóa".
        tx.adjust(b.getId(), adjust(DEC, null));
        List<SuggestionDTO> back = pending(NOV, DEC_5);
        assertThat(back).extracting(SuggestionDTO::getRecurringItemId).containsExactly(item2);
        assertThat(back.get(0).isPeriodClosed()).isTrue();
    }
}
