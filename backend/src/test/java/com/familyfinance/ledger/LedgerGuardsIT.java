package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** US1 / T020: các ràng buộc của sổ cái. */
class LedgerGuardsIT extends AbstractLedgerIT {

    @Autowired
    TransactionService service;

    @Autowired
    AccountService accountService;

    @Test
    void voidTwice_isRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        TransactionResponse t = service.save(TxFactory.income(cash, 500, M));
        service.delete(t.getId(), null);

        assertThatThrownBy(() -> service.delete(t.getId(), null)).hasStackTraceContaining("TX_ALREADY_VOIDED");
        assertThatThrownBy(() -> service.save(TxFactory.edit(t, 600))).hasStackTraceContaining("TX_ALREADY_VOIDED");
    }

    @Test
    void staleVersion_isRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        TransactionResponse t = service.save(TxFactory.income(cash, 500, M));
        service.save(TxFactory.edit(t, 700));            // version -> 2

        TransactionRequest stale = TxFactory.edit(t, 800);           // vẫn gửi expectedVersion = 1
        assertThatThrownBy(() -> service.save(stale)).hasStackTraceContaining("TX_VERSION_CONFLICT");
        assertThat(balance(cash)).isEqualTo(700);
    }

    @Test
    void sameRequestId_isRecordedOnce() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");

        TransactionRequest a = TxFactory.income(cash, 500, M);
        a.setRequestId("req-1");
        TransactionRequest b = TxFactory.income(cash, 500, M);
        b.setRequestId("req-1");

        TransactionResponse first = service.save(a);
        TransactionResponse second = service.save(b);

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(balance(cash)).isEqualTo(500);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM transactions WHERE family_id = ?", Integer.class, fam))
                .isEqualTo(1);
    }

    @Test
    void transferToSameAccount_isRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        service.save(TxFactory.income(cash, 500, M));

        assertThatThrownBy(() -> service.save(TxFactory.transfer(cash, cash, 100, M)))
                .hasStackTraceContaining("SAME_ACCOUNT");
    }

    @Test
    void expenseWithAccountToSet_isNormalizedToSourceOnly() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        service.save(TxFactory.income(cash, 500, M));

        TransactionRequest e = TxFactory.expense(cash, 100, M);
        e.setAccountTo(cash); // dữ liệu kiểu cũ: chi tiêu khai cả nguồn lẫn đích
        TransactionResponse saved = service.save(e);

        assertThat(saved.getAccountTo()).isNull();
        assertThat(balance(cash)).isEqualTo(400);
        assertReconciled(fam);
    }

    @Test
    void negativeBalance_rejectedExceptForAdvance() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        UUID advance = newAccount(fam, "ADVANCE", "Ứng trước");

        assertThatThrownBy(() -> service.save(TxFactory.transfer(fund, cash, 100, M)))
                .hasStackTraceContaining("NEGATIVE_BALANCE");
        assertThat(balance(fund)).isZero();

        service.save(TxFactory.expense(advance, 100, M));
        assertThat(balance(advance)).isEqualTo(-100);

        // Thu vào một tài khoản đang âm (theo sổ cái) không bị chặn
        TransactionResponse deposit = service.save(TxFactory.income(fund, 100, M));
        service.save(TxFactory.expense(fund, 60, M));
        service.delete(deposit.getId(), null);            // hủy khoản nạp: quỹ -60
        service.save(TxFactory.income(fund, 10, M));
        assertThat(ledgerBalance(fund)).isEqualTo(-50);
        assertReconciled(fam);
    }

    /** T093 / FR-008: kiểm tra số dư âm dựa trên sổ cái, không dựa trên cache accounts.balance. */
    @Test
    void negativeCheck_usesLedgerNotCache() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        service.save(TxFactory.income(fund, 100, M));

        // Cache bị lệch (dữ liệu cũ): đang lưu 1.000.000 nhưng sổ cái chỉ có 100
        forceLegacyBalance(fund, 1_000_000);

        assertThatThrownBy(() -> service.save(TxFactory.expense(fund, 500, M)))
                .hasStackTraceContaining("NEGATIVE_BALANCE");
        assertThat(ledgerBalance(fund)).isEqualTo(100);

        // Số dư trả cho frontend (GET /api/accounts) cũng lấy từ sổ cái
        assertThat(accountService.listByFamily(fam))
                .singleElement()
                .satisfies(a -> assertThat(a.getBalance()).isEqualTo(100L));
    }

    @Test
    void ledgerRows_cannotBeUpdatedOrDeleted() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        service.save(TxFactory.income(cash, 500, M));

        assertThatThrownBy(() -> jdbc.update("UPDATE ledger_entries SET amount = 1 WHERE family_id = ?", fam))
                .hasStackTraceContaining("LEDGER_IMMUTABLE");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_lines WHERE family_id = ?", fam))
                .hasStackTraceContaining("LEDGER_IMMUTABLE");
    }

    /** T092 / FR-008: số dư cache chỉ đổi qua sổ cái, không sửa tay được. */
    @Test
    void accountBalance_cannotBeEditedDirectly() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        service.save(TxFactory.income(cash, 500, M));

        assertThatThrownBy(() -> jdbc.update("UPDATE accounts SET balance = 999 WHERE id = ?", cash))
                .hasStackTraceContaining("BALANCE_READONLY");
        // Đổi cột khác vẫn được; số dư giữ nguyên
        jdbc.update("UPDATE accounts SET name = 'Chung (đổi tên)' WHERE id = ?", cash);

        assertThat(balance(cash)).isEqualTo(500);
        assertReconciled(fam);
    }

    @Test
    void otherFamily_cannotTouchTransaction() {
        UUID famA = newFamily();
        UUID famB = newFamily();
        UUID userA = newUser(famA);
        UUID userB = newUser(famB);
        UUID cashA = newAccount(famA, "CASH", "A");

        loginAs(userA, famA);
        TransactionResponse t = service.save(TxFactory.income(cashA, 500, M));

        loginAs(userB, famB);
        assertThatThrownBy(() -> service.delete(t.getId(), null)).hasStackTraceContaining("TX_FAMILY_MISMATCH");
        assertThatThrownBy(() -> service.save(TxFactory.income(cashA, 10, M)))
                .hasStackTraceContaining("TX_FAMILY_MISMATCH");
        assertThat(service.history(t.getId())).isEmpty();
    }

    /** T069 / US3 AS10: mọi tháng <= tháng chốt muộn nhất đều bị khóa, kể cả tháng chưa từng có dữ liệu. */
    @Test
    void writesIntoMonthsUpToLatestClosed_areRejected_evenWithoutPeriodRow() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        TransactionResponse t = service.save(TxFactory.income(cash, 1_000, M));   // dữ liệu đầu tiên: 2026-12
        markClosed(fam, M);
        int rowsBefore = periodRows(fam);
        long entriesBefore = jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE family_id = ?", Long.class, fam);

        // Tháng trước mọi dữ liệu, chưa từng có hàng kỳ
        assertThatThrownBy(() -> service.save(TxFactory.income(cash, 10, "2026-06")))
                .hasStackTraceContaining("PERIOD_CLOSED");
        // Chính tháng đã chốt: tạo, sửa, hủy
        assertThatThrownBy(() -> service.save(TxFactory.income(cash, 10, M))).hasStackTraceContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> service.save(TxFactory.edit(t, 900))).hasStackTraceContaining("PERIOD_CLOSED");
        assertThatThrownBy(() -> service.delete(t.getId(), null)).hasStackTraceContaining("PERIOD_CLOSED");

        assertThat(periodRows(fam)).isEqualTo(rowsBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounting_periods WHERE family_id = ? AND month = '2026-06'",
                Integer.class, fam)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE family_id = ?", Long.class, fam))
                .isEqualTo(entriesBefore);
        assertThat(balance(cash)).isEqualTo(1_000);

        // Tháng sau tháng chốt muộn nhất vẫn ghi được
        service.save(TxFactory.income(cash, 10, "2027-01"));
        assertThat(balance(cash)).isEqualTo(1_010);
    }

    /** T085 / FR-012: hủy không bị chặn bởi quy tắc âm; sửa xét thay đổi ròng. */
    @Test
    void cancelMayGoNegative_andEditsAreCheckedOnNetChange() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID fund = newAccount(fam, "FUND", "Quỹ");

        TransactionResponse deposit = service.save(TxFactory.income(fund, 1_000, M));
        TransactionResponse spend = service.save(TxFactory.expense(fund, 600, M));
        assertThat(balance(fund)).isEqualTo(400);

        // Hủy khoản nạp khi quỹ đã chi một phần: được, quỹ xuống âm
        service.delete(deposit.getId(), null);
        assertThat(balance(fund)).isEqualTo(-600);

        // Sửa giảm khoản chi trên tài khoản đang âm: thay đổi ròng +100 -> được
        TransactionResponse smaller = service.save(TxFactory.edit(spend, 500));
        assertThat(balance(fund)).isEqualTo(-500);

        // Sửa tăng khoản chi: thay đổi ròng -200 và số dư sau < 0 -> từ chối
        assertThatThrownBy(() -> service.save(TxFactory.edit(smaller, 700))).hasStackTraceContaining("NEGATIVE_BALANCE");
        assertThat(balance(fund)).isEqualTo(-500);
        assertReconciled(fam);
    }
}
