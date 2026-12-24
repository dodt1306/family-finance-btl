package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.LoanPaymentRequest;
import com.familyfinance.dto.LoanPaymentResultDTO;
import com.familyfinance.dto.PaymentSuggestionDTO;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 004 US2 / T021: gợi ý, trả tách gốc / lãi, sửa / hủy cả nhóm, "Trong đó lãi vay". */
class LoanPaymentIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService transactionService;

    static final LocalDate PAY_DATE = LocalDate.of(2026, 12, 20);

    private UUID fam;
    private UUID salary;

    private UUID setup() {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 300_000_000, M));
        return newLoan();
    }

    private InstallmentDTO inst(UUID loan, int no, LocalDate today) {
        return loanService.schedule(loan, today).getInstallments().stream()
                .filter(i -> i.getInstallmentNo() == no).findFirst().orElseThrow();
    }

    private int loanPaymentRows(UUID loan) {
        return jdbc.queryForObject("SELECT count(*) FROM loan_payments WHERE liability_id = ?", Integer.class, loan);
    }

    @Test
    void payWithSuggestion_resend_edit_delete() {
        UUID loan = setup();

        PaymentSuggestionDTO s = loanService.suggestion(loan, PAY_DATE);
        assertThat(s.getInstallmentNo()).isEqualTo(6);
        assertThat(s.getPrincipal()).isEqualTo(5_038_000L);
        assertThat(s.getInterest()).isEqualTo(6_752_227L);
        assertThat(s.getTotal()).isEqualTo(11_790_227L);
        assertThat(s.getPaymentDate()).isEqualTo(PAY_DATE);
        assertThat(s.getClosingMonth()).isEqualTo("2026-12");
        assertThat(s.isCurrentMonthAlreadyPaid()).isFalse();

        long expenseBefore = monthExpense(fam, M);
        LoanPaymentRequest req = loanPay(salary, 6, s.getPrincipal(), s.getInterest(), PAY_DATE);
        req.setRequestId("lp-1");
        LoanPaymentResultDTO r = loanService.pay(loan, req);

        assertThat(r.getPrincipalTransaction().getLiabilityId()).isEqualTo(loan);
        assertThat(r.getInterestTransaction().getLiabilityId()).isNull();
        assertThat(r.getPrincipalTransaction().getAmount()).isEqualTo(5_038_000L);
        assertThat(r.getInterestTransaction().getAmount()).isEqualTo(6_752_227L);
        assertThat(remaining(loan)).isEqualTo(1_969_772_000L);
        assertThat(balance(salary)).isEqualTo(300_000_000L - 11_790_227L);
        assertThat(monthExpense(fam, M) - expenseBefore).isEqualTo(11_790_227L);
        assertThat(loanInterestOf(fam, M)).isEqualTo(6_752_227L);
        assertThat(inst(loan, 6, PAY_DATE).getStatus()).isEqualTo("PAID");

        // Gửi lại cùng requestId: không ghi thêm.
        LoanPaymentResultDTO again = loanService.pay(loan, req);
        assertThat(again.getPaymentGroup()).isEqualTo(r.getPaymentGroup());
        assertThat(loanPaymentRows(loan)).isEqualTo(2);
        assertThat(remaining(loan)).isEqualTo(1_969_772_000L);

        // Gợi ý tiếp theo: kỳ 7, kỳ tháng này đã trả.
        PaymentSuggestionDTO next = loanService.suggestion(loan, PAY_DATE);
        assertThat(next.getInstallmentNo()).isEqualTo(7);
        assertThat(next.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 24));
        assertThat(next.isCurrentMonthAlreadyPaid()).isTrue();

        // Sửa lãi thành 6.800.000: dư nợ không đổi theo lãi.
        LoanPaymentRequest edit = loanPay(salary, 6, 5_038_000L, 6_800_000L, PAY_DATE);
        edit.setPaymentGroup(r.getPaymentGroup());
        edit.setExpectedPrincipalVersion(r.getPrincipalTransaction().getVersion());
        edit.setExpectedInterestVersion(r.getInterestTransaction().getVersion());
        LoanPaymentResultDTO edited = loanService.updatePayment(loan, edit);
        assertThat(edited.getInterestTransaction().getAmount()).isEqualTo(6_800_000L);
        assertThat(remaining(loan)).isEqualTo(1_969_772_000L);
        assertThat(loanInterestOf(fam, M)).isEqualTo(6_800_000L);
        assertThat(inst(loan, 6, PAY_DATE).getStatus()).isEqualTo("PAID");

        // Hủy qua DELETE /api/liabilities/{transactionId}: cả nhóm.
        liabilityService.deletePayment(r.getPrincipalTransaction().getId(), null);
        assertThat(transactionService.reload(r.getPrincipalTransaction().getId()).getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertThat(transactionService.reload(r.getInterestTransaction().getId()).getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertThat(remaining(loan)).isEqualTo(1_974_810_000L);
        assertThat(loanInterestOf(fam, M)).isZero();
        assertThat(balance(salary)).isEqualTo(300_000_000L);
        assertThat(inst(loan, 6, PAY_DATE).getStatus()).isEqualTo("UPCOMING");
        assertThat(loanService.suggestion(loan, PAY_DATE).getInstallmentNo()).isEqualTo(6);

        // Lịch sử khoản nợ: có thành phần gốc / lãi, dòng lãi không chạm số còn lại.
        var history = liabilityService.history(loan);
        assertThat(history.getItems()).anyMatch(i -> "INTEREST".equals(i.getComponent()) && i.getAmount() == 0
                && i.getInterestAmount() != null && i.getInstallmentNo() == 6);
        assertThat(history.getItems()).anyMatch(i -> "PRINCIPAL".equals(i.getComponent()));
        assertThat(history.getItems()).anyMatch(i -> "TERM_CHANGE".equals(i.getSource()));
        assertThat(history.getRemaining()).isEqualTo(1_974_810_000L);

        assertReconciled(fam);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void payLate_inNextMonth_isPaidLate() {
        UUID loan = setup();
        LocalDate late = LocalDate.of(2027, 1, 3);
        PaymentSuggestionDTO s = loanService.suggestion(loan, late);
        assertThat(s.getInstallmentNo()).isEqualTo(6);
        assertThat(s.getClosingMonth()).isEqualTo("2027-01");
        assertThat(s.getStatus()).isEqualTo("OVERDUE");
        assertThat(s.getOverdueDays()).isEqualTo(10);

        loanService.pay(loan, loanPay(salary, 6, s.getPrincipal(), s.getInterest(), late));
        assertThat(inst(loan, 6, late).getStatus()).isEqualTo("PAID_LATE");
        assertThat(loanInterestOf(fam, "2027-01")).isEqualTo(6_752_227L);
        assertThat(loanInterestOf(fam, M)).isZero();
    }

    @Test
    void partialPrincipal_suggestsTheRest() {
        UUID loan = setup();
        loanService.pay(loan, loanPay(salary, 6, 2_038_000L, 6_752_227L, PAY_DATE));
        assertThat(inst(loan, 6, PAY_DATE).getStatus()).isEqualTo("PARTIAL");

        PaymentSuggestionDTO s = loanService.suggestion(loan, PAY_DATE);
        assertThat(s.getInstallmentNo()).isEqualTo(6);
        assertThat(s.isPartial()).isTrue();
        assertThat(s.getPrincipal()).isEqualTo(3_000_000L);
        assertThat(s.getInterest()).isZero();

        loanService.pay(loan, loanPay(salary, 6, 3_000_000L, 0, PAY_DATE));
        assertThat(inst(loan, 6, PAY_DATE).getStatus()).isEqualTo("PAID");
        assertThat(errorCode(() -> loanService.pay(loan, loanPay(salary, 6, 1_000L, 0, PAY_DATE))))
                .isEqualTo("INSTALLMENT_INVALID");
        assertThat(errorCode(() -> loanService.pay(loan, loanPay(salary, 999, 1_000L, 0, PAY_DATE))))
                .isEqualTo("INSTALLMENT_INVALID");
        assertThat(errorCode(() -> loanService.pay(loan, loanPay(salary, 3, 1_000L, 0, PAY_DATE))))
                .isEqualTo("INSTALLMENT_INVALID");
    }

    @Test
    void editInClosedMonth_isPeriodClosed() {
        UUID loan = setup();
        LoanPaymentResultDTO r = loanService.pay(loan, loanPay(salary, 6, 5_038_000L, 6_752_227L, PAY_DATE));
        markClosed(fam, M);

        LoanPaymentRequest edit = loanPay(salary, 6, 5_038_000L, 6_800_000L, PAY_DATE);
        edit.setPaymentGroup(r.getPaymentGroup());
        edit.setExpectedPrincipalVersion(r.getPrincipalTransaction().getVersion());
        edit.setExpectedInterestVersion(r.getInterestTransaction().getVersion());
        assertThat(errorCode(() -> loanService.updatePayment(loan, edit))).isEqualTo("PERIOD_CLOSED");
        assertThat(errorCode(() -> liabilityService.deletePayment(r.getInterestTransaction().getId(), null)))
                .isEqualTo("PERIOD_CLOSED");
        assertThat(remaining(loan)).isEqualTo(1_969_772_000L);
    }

    @Test
    void debtWithoutSchedule_oldPayStillDeductsFullAmount() {
        UUID loan = setup();
        UUID bnpl = newLiability(fam, 3_000_000L);
        liabilityService.pay(bnpl, payRequest(fam, salary, 1_000_000L, M));
        assertThat(remaining(bnpl)).isEqualTo(2_000_000L);
        assertThat(errorCode(() -> loanService.suggestion(bnpl, PAY_DATE))).isEqualTo("LOAN_NOT_FOUND");
        assertThat(remaining(loan)).isEqualTo(1_974_810_000L);
    }
}
