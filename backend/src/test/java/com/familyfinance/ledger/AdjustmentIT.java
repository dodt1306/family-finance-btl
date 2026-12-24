package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.AdjustResultDTO;
import com.familyfinance.dto.LedgerEntryDTO;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.dto.UndoAdjustmentRequest;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.MonthSummaryService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** US4 / T055, T070, T081: điều chỉnh giao dịch của tháng đã chốt vào tháng đang mở. */
class AdjustmentIT extends AbstractLedgerIT {

    private static final String OCT = "2026-10";
    private static final String NOV = "2026-11";

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;

    @Autowired
    MonthSummaryService summary;

    @Autowired
    LiabilityService liabilityService;

    @Test
    void reverseOnly_keepsClosingIntact_andCountsAsPositiveAdjustment() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 100_000, OCT));
        UUID closingId = closing.close(null, OCT).getClosingId();
        List<Map<String, Object>> snapshot = closingBalances(closingId);

        AdjustResultDTO r = tx.adjust(wrong.getId(), adjust("Nhập trùng", NOV, null));

        assertThat(r.getOriginal().getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertThat(r.getReplacement()).isNull();
        assertThat(closingBalances(closingId)).isEqualTo(snapshot);
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isEqualTo(100_000);   // R11: đảo một khoản chi = +
        assertThat(summary.summary(fam, NOV).expense()).isZero();
        assertThat(summary.summary(fam, OCT).expense()).isEqualTo(100_000);           // tháng đã chốt không đổi
        assertThat(balance(cash)).isEqualTo(1_000_000);

        List<LedgerEntryDTO> history = tx.history(wrong.getId());
        LedgerEntryDTO adj = history.get(history.size() - 1);
        assertThat(adj.getKind()).isEqualTo("ADJUSTMENT");
        assertThat(adj.getReversesEntryId()).isNotNull();
        assertThat(adj.getClosingMonth()).isEqualTo(NOV);
        assertThat(adj.getReason()).isEqualTo("Nhập trùng");
        assertReconciled(fam);
    }

    @Test
    void withReplacement_createsNewTransaction_andNetsDifference() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 100_000, OCT));
        closing.close(null, OCT);

        AdjustResultDTO r = tx.adjust(wrong.getId(), adjust("Sai số tiền", NOV, TxFactory.expense(cash, 120_000, NOV)));

        TransactionResponse rep = r.getReplacement();
        assertThat(rep.getStatus()).isEqualTo(TransactionStatus.ACTIVE);
        assertThat(rep.getClosingMonth()).isEqualTo(NOV);
        assertThat(rep.getSource()).isEqualTo(TransactionSource.ADJUSTMENT);
        assertThat(rep.getAdjustsTransactionId()).isEqualTo(wrong.getId());
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isEqualTo(100_000 - 120_000);
        assertThat(balance(cash)).isEqualTo(880_000);

        // Sửa giao dịch thay thế trong tháng mở: vẫn tính vào "điều chỉnh kỳ trước", không vào chi tháng 11
        tx.save(TxFactory.edit(rep, 110_000));
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isEqualTo(100_000 - 110_000);
        assertThat(summary.summary(fam, NOV).expense()).isZero();
        assertReconciled(fam);
    }

    @Test
    void guards() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000, OCT));
        TransactionResponse closedTx = tx.save(TxFactory.expense(cash, 100, OCT));
        TransactionResponse openTx = tx.save(TxFactory.expense(cash, 50, NOV));
        closing.close(null, OCT);

        assertThatThrownBy(() -> tx.adjust(closedTx.getId(), adjust(" ", NOV, null)))
                .hasStackTraceContaining("REASON_REQUIRED");
        assertThatThrownBy(() -> tx.adjust(openTx.getId(), adjust("sai", NOV, null)))
                .hasStackTraceContaining("ADJUST_TARGET_OPEN");
        assertThatThrownBy(() -> tx.adjust(closedTx.getId(), adjust("sai", OCT, null)))
                .hasStackTraceContaining("PERIOD_CLOSED");

        tx.adjust(closedTx.getId(), adjust("sai", NOV, null));
        assertThatThrownBy(() -> tx.adjust(closedTx.getId(), adjust("lần 2", NOV, null)))
                .hasStackTraceContaining("TX_ALREADY_VOIDED");
    }

    /** T081: điều chỉnh khoản trả nợ hoàn số nợ còn lại cho phần đảo, trừ lại cho phần thay thế. */
    @Test
    void adjustingDebtPayment_updatesRemainingAmount() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID liability = newLiability(fam, 10_000_000);
        tx.save(TxFactory.income(cash, 5_000_000, OCT));
        TransactionResponse paid = liabilityService.pay(liability, payRequest(fam, cash, 2_000_000, OCT));
        closing.close(null, OCT);
        assertThat(remaining(liability)).isEqualTo(8_000_000);

        TransactionRequest corrected = TxFactory.expense(cash, 1_500_000, NOV);
        corrected.setLiabilityId(liability);
        tx.adjust(paid.getId(), adjust("Trả nhầm số tiền", NOV, corrected));

        assertThat(remaining(liability)).isEqualTo(8_500_000);
        assertThat(balance(cash)).isEqualTo(3_500_000);
        assertReconciled(fam);
    }

    /* ================= 012: hoàn tác điều chỉnh ================= */

    @Test
    void undoReverseOnly_restoresOriginal_andAdjustmentNetBackToZero() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 100_000, OCT));
        UUID closingId = closing.close(null, OCT).getClosingId();
        List<Map<String, Object>> snapshot = closingBalances(closingId);
        tx.adjust(wrong.getId(), adjust("Tưởng nhập trùng", NOV, null));
        assertThat(tx.liveAdjustments(NOV)).singleElement()
                .satisfies(a -> {
                    assertThat(a.getOriginalId()).isEqualTo(wrong.getId());
                    assertThat(a.getReplacementId()).isNull();
                    assertThat(a.isUndoable()).isTrue();
                });

        AdjustResultDTO r = tx.undoAdjustment(wrong.getId(), undo("Không trùng, giữ lại"));

        assertThat(r.getOriginal().getStatus()).isEqualTo(TransactionStatus.ACTIVE);
        assertThat(r.getOriginal().getClosingMonth()).isEqualTo(OCT);
        assertThat(r.getReplacement()).isNull();
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isZero();
        assertThat(summary.summary(fam, NOV).expense()).isZero();
        assertThat(summary.summary(fam, OCT).expense()).isEqualTo(100_000);
        assertThat(closingBalances(closingId)).isEqualTo(snapshot);
        assertThat(balance(cash)).isEqualTo(900_000);
        assertThat(tx.liveAdjustments(NOV)).isEmpty();

        LedgerEntryDTO restore = last(tx.history(wrong.getId()));
        assertThat(restore.getKind()).isEqualTo("ADJUSTMENT");
        assertThat(restore.getReversesEntryId()).isNull();
        assertThat(restore.getAdjustsTransactionId()).isEqualTo(wrong.getId());
        assertThat(restore.getClosingMonth()).isEqualTo(NOV);
        assertThat(restore.getReason()).isEqualTo("Không trùng, giữ lại");

        // Gốc lại điều chỉnh được như cũ.
        tx.adjust(wrong.getId(), adjust("Lần này trùng thật", NOV, null));
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isEqualTo(100_000);
        assertThat(balance(cash)).isEqualTo(1_000_000);
        assertReconciled(fam);
    }

    @Test
    void undoWithReplacement_voidsReplacement_andRestoresOriginal() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 100_000, OCT));
        closing.close(null, OCT);
        AdjustResultDTO adjusted = tx.adjust(wrong.getId(),
                adjust("Sai số tiền", NOV, TxFactory.expense(cash, 120_000, NOV)));
        UUID repId = adjusted.getReplacement().getId();
        tx.save(TxFactory.edit(adjusted.getReplacement(), 130_000));   // sửa thay thế trước khi hoàn tác
        assertThat(tx.liveAdjustments(NOV)).singleElement()
                .satisfies(a -> {
                    assertThat(a.getReplacementId()).isEqualTo(repId);
                    assertThat(a.getReplacementAmount()).isEqualTo(130_000);
                });

        AdjustResultDTO r = tx.undoAdjustment(wrong.getId(), undo("Số cũ mới đúng"));

        assertThat(r.getOriginal().getStatus()).isEqualTo(TransactionStatus.ACTIVE);
        assertThat(r.getReplacement().getId()).isEqualTo(repId);
        assertThat(r.getReplacement().getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertThat(summary.summary(fam, NOV).adjustmentNet()).isZero();
        assertThat(summary.summary(fam, NOV).expense()).isZero();
        assertThat(balance(cash)).isEqualTo(900_000);
        assertThat(tx.liveAdjustments(NOV)).isEmpty();
        assertReconciled(fam);
    }

    @Test
    void undoGuards() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse plain = tx.save(TxFactory.expense(cash, 10_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 1_000_000 - 10_000, OCT));
        closing.close(null, OCT);

        assertThatThrownBy(() -> tx.undoAdjustment(plain.getId(), undo("không có gì")))
                .hasStackTraceContaining("ADJUSTMENT_NOT_FOUND");

        tx.adjust(wrong.getId(), adjust("Nhập nhầm", NOV, null));
        assertThatThrownBy(() -> tx.undoAdjustment(wrong.getId(), undo(" ")))
                .hasStackTraceContaining("REASON_REQUIRED");

        // Đã tiêu số tiền được hoàn lại: ghi lại khoản chi cũ sẽ làm tài khoản âm.
        TransactionResponse spent = tx.save(TxFactory.expense(cash, 500_000, NOV));
        assertThatThrownBy(() -> tx.undoAdjustment(wrong.getId(), undo("giữ lại")))
                .hasStackTraceContaining("NEGATIVE_BALANCE");
        tx.delete(spent.getId(), null);

        // Tháng ghi điều chỉnh đã chốt: không hoàn tác được.
        closing.close(null, NOV);
        assertThat(tx.liveAdjustments(NOV)).singleElement().satisfies(a -> assertThat(a.isUndoable()).isFalse());
        assertThatThrownBy(() -> tx.undoAdjustment(wrong.getId(), undo("giữ lại")))
                .hasStackTraceContaining("PERIOD_CLOSED");
    }

    @Test
    void undoTwice_secondIsRejected_sameRequestIdIsIdempotent() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000_000, OCT));
        TransactionResponse wrong = tx.save(TxFactory.expense(cash, 100_000, OCT));
        closing.close(null, OCT);
        tx.adjust(wrong.getId(), adjust("Nhập nhầm", NOV, null));

        UndoAdjustmentRequest req = undo("giữ lại");
        req.setRequestId(UUID.randomUUID().toString());
        tx.undoAdjustment(wrong.getId(), req);
        tx.undoAdjustment(wrong.getId(), req);   // gửi lại: không ghi thêm
        assertThat(balance(cash)).isEqualTo(900_000);

        assertThatThrownBy(() -> tx.undoAdjustment(wrong.getId(), undo("lần 2")))
                .hasStackTraceContaining("ADJUSTMENT_NOT_FOUND");
        assertReconciled(fam);
    }

    /** Hoàn tác điều chỉnh khoản trả nợ: số nợ còn lại trở về như trước khi điều chỉnh. */
    @Test
    void undoDebtPaymentAdjustment_restoresRemainingAmount() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID liability = newLiability(fam, 10_000_000);
        tx.save(TxFactory.income(cash, 5_000_000, OCT));
        TransactionResponse paid = liabilityService.pay(liability, payRequest(fam, cash, 2_000_000, OCT));
        closing.close(null, OCT);
        TransactionRequest corrected = TxFactory.expense(cash, 1_500_000, NOV);
        corrected.setLiabilityId(liability);
        tx.adjust(paid.getId(), adjust("Trả nhầm số tiền", NOV, corrected));
        assertThat(remaining(liability)).isEqualTo(8_500_000);

        tx.undoAdjustment(paid.getId(), undo("Số cũ đúng"));

        assertThat(remaining(liability)).isEqualTo(8_000_000);
        assertThat(balance(cash)).isEqualTo(3_000_000);
        assertReconciled(fam);
    }

    private static UndoAdjustmentRequest undo(String reason) {
        UndoAdjustmentRequest r = new UndoAdjustmentRequest();
        r.setReason(reason);
        return r;
    }

    private static LedgerEntryDTO last(List<LedgerEntryDTO> entries) {
        return entries.get(entries.size() - 1);
    }

    private static AdjustRequest adjust(String reason, String month, TransactionRequest replacement) {
        AdjustRequest r = new AdjustRequest();
        r.setReason(reason);
        r.setClosingMonth(month);
        r.setReplacement(replacement);
        return r;
    }

    private List<Map<String, Object>> closingBalances(UUID closingId) {
        return jdbc.queryForList("SELECT * FROM monthly_closing_balances WHERE closing_id = ? ORDER BY account_id", closingId);
    }
}
