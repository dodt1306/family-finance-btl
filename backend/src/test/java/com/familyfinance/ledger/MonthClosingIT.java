package com.familyfinance.ledger;

import com.familyfinance.dto.ClosingAccountBalanceDTO;
import com.familyfinance.dto.ClosingDTO;
import com.familyfinance.dto.ClosingPreviewDTO;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** US3 / T040, T072, T073: xem trước, chốt bất biến, khóa kỳ, chuyển kết quả có dấu. */
class MonthClosingIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;

    @Autowired
    LiabilityService liabilityService;

    @Test
    void preview_writesNothing() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000, "2026-10"));
        int rows = periodRows(fam);

        ClosingPreviewDTO empty = closing.preview("2027-03");          // tháng chưa có dữ liệu
        ClosingPreviewDTO withData = closing.preview("2026-10");

        assertThat(periodRows(fam)).isEqualTo(rows);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM monthly_closing WHERE family_id = ?", Integer.class, fam))
                .isZero();
        assertThat(empty.getPeriodStatus()).isEqualTo("OPEN");
        assertThat(withData.isCanClose()).isTrue();
        assertThat(withData.getTotalIncome()).isEqualTo(1_000);
        assertThat(withData.getResult()).isEqualTo(1_000);
    }

    @Test
    void close_createsImmutableSnapshot_andRejectsSecondClose() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        tx.save(TxFactory.income(cash, 1_000, "2026-10"));
        tx.save(TxFactory.expense(cash, 300, "2026-10"));
        tx.save(TxFactory.transfer(cash, fund, 200, "2026-10"));

        ClosingDTO c = closing.close(null, "2026-10");

        assertThat(c.getClosingId()).isNotNull();
        assertThat(c.getTotalIncome()).isEqualTo(1_000);
        assertThat(c.getTotalExpense()).isEqualTo(300);
        assertThat(c.getTotalAllocation()).isEqualTo(200);
        assertThat(c.getResult()).isEqualTo(500);
        assertThat(c.getCarryOver()).isEqualTo(500);
        assertThat(c.getPeriodStatus()).isEqualTo("CLOSED");
        assertThat(c.getAccounts()).hasSize(2);
        for (ClosingAccountBalanceDTO a : c.getAccounts()) {
            assertThat(a.getClosingBalance())
                    .isEqualTo(a.getOpeningBalance() + a.getTotalIncrease() - a.getTotalDecrease());
            assertThat(a.getClosingBalance()).isEqualTo(balance(a.getAccountId()));
        }
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM monthly_closing WHERE family_id = ? AND month = '2026-10' AND status = 'ACTIVE'",
                Integer.class, fam)).isEqualTo(1);

        assertThatThrownBy(() -> closing.close(null, "2026-10")).hasStackTraceContaining("MONTH_ALREADY_CLOSED");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM monthly_closing_balances WHERE closing_id = ?", c.getClosingId()))
                .hasStackTraceContaining("LEDGER_IMMUTABLE");
        assertThatThrownBy(() -> jdbc.update("UPDATE monthly_closing SET result = 0 WHERE id = ?", c.getClosingId()))
                .hasStackTraceContaining("LEDGER_IMMUTABLE");
    }

    @Test
    void close_requiresPreviousMonthWithData_firstAndEmptyMonthsMayClose() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");

        // Tháng đầu tiên, không có dữ liệu nào: chốt được, số dư cuối = đầu
        ClosingDTO first = closing.close(null, "2026-05");
        assertThat(first.getResult()).isZero();

        UUID fam2 = newFamily();
        loginAs(newUser(fam2), fam2);
        UUID cash2 = newAccount(fam2, "CASH", "Chung");
        tx.save(TxFactory.income(cash2, 1_000, "2026-09"));
        tx.save(TxFactory.income(cash2, 500, "2026-10"));

        assertThat(closing.preview("2026-10").getBlockingReason()).isEqualTo("PREV_MONTH_NOT_CLOSED");
        assertThatThrownBy(() -> closing.close(null, "2026-10")).hasStackTraceContaining("PREV_MONTH_NOT_CLOSED");
        assertThat(cash).isNotNull();
    }

    /** T073 / US3 AS9: tháng trống nằm giữa vẫn phải chốt trước. */
    @Test
    void emptyGapMonth_mustBeClosedFirst() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000, "2026-08"));
        tx.save(TxFactory.income(cash, 500, "2026-10"));

        closing.close(null, "2026-08");
        assertThatThrownBy(() -> closing.close(null, "2026-10")).hasStackTraceContaining("PREV_MONTH_NOT_CLOSED");

        ClosingDTO gap = closing.close(null, "2026-09");
        ClosingAccountBalanceDTO gapCash = gap.getAccounts().get(0);
        assertThat(gapCash.getClosingBalance()).isEqualTo(gapCash.getOpeningBalance()).isEqualTo(1_000);

        ClosingDTO oct = closing.close(null, "2026-10");
        assertThat(oct.getAccounts().get(0).getClosingBalance()).isEqualTo(1_500);
    }

    @Test
    void afterClose_writesIntoThatMonthAreRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID liability = newLiability(fam, 1_000_000);
        TransactionResponse inc = tx.save(TxFactory.income(cash, 5_000, "2026-10"));
        TransactionResponse open = tx.save(TxFactory.expense(cash, 100, "2026-11"));
        closing.close(null, "2026-10");

        assertThatThrownBy(() -> tx.save(TxFactory.income(cash, 10, "2026-10"))).hasStackTraceContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> tx.save(TxFactory.edit(inc, 6_000))).hasStackTraceContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> tx.delete(inc.getId(), null)).hasStackTraceContaining("PERIOD_CLOSED");
        // Chuyển giao dịch của tháng mở về tháng đã chốt
        assertThatThrownBy(() -> tx.save(TxFactory.edit(open, 100, "2026-10"))).hasStackTraceContaining("PERIOD_CLOSED");
        // Trả nợ
        assertThatThrownBy(() -> liabilityService.pay(liability, payRequest(fam, cash, 100, "2026-10")))
                .hasStackTraceContaining("PERIOD_CLOSED");
        assertThat(remaining(liability)).isEqualTo(1_000_000);
        // Giao dịch định kỳ
        Transaction recurring = new Transaction();
        recurring.setFamilyId(fam);
        recurring.setType(TransactionType.INCOME);
        recurring.setAmount(10L);
        recurring.setAccountTo(cash);
        recurring.setDate(LocalDate.of(2026, 10, 1));
        recurring.setClosingMonth("2026-10");
        recurring.setOwnerType(OwnerType.FAMILY);
        recurring.setSource(TransactionSource.RECURRING);
        assertThatThrownBy(() -> tx.executeAsSystem(recurring, "REC:test:2026-10")).hasStackTraceContaining("PERIOD_CLOSED");

        assertThat(balance(cash)).isEqualTo(4_900);
        assertReconciled(fam);
    }

    @Test
    void nextMonthOpensAtPreviousClosing_andCarriesSignedResult() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID advance = newAccount(fam, "ADVANCE", "Ứng trước");
        tx.save(TxFactory.income(cash, 3_000, "2026-10"));
        tx.save(TxFactory.expense(advance, 500, "2026-10"));

        ClosingDTO oct = closing.close(null, "2026-10");
        assertThat(oct.getResult()).isEqualTo(2_500);

        ClosingPreviewDTO nov = closing.preview("2026-11");
        assertThat(nov.getCarryIn()).isEqualTo(2_500);
        Map<UUID, Long> octClosing = oct.getAccounts().stream()
                .collect(Collectors.toMap(ClosingAccountBalanceDTO::getAccountId, ClosingAccountBalanceDTO::getClosingBalance));
        nov.getAccounts().forEach(a -> assertThat(a.getOpeningBalance()).isEqualTo(octClosing.get(a.getAccountId())));

        // Tháng 11 thiếu (chi từ ứng trước, không có thu): kết quả âm được chuyển nguyên vẹn
        tx.save(TxFactory.expense(advance, 4_000, "2026-11"));
        ClosingDTO novClosed = closing.close(null, "2026-11");
        assertThat(novClosed.getResult()).isEqualTo(2_500 - 4_000);
        assertThat(closing.preview("2026-12").getCarryIn()).isEqualTo(-1_500);
    }
}
