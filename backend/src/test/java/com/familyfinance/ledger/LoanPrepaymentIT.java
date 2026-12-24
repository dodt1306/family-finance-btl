package com.familyfinance.ledger;

import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.InstallmentPrincipalRequest;
import com.familyfinance.dto.LoanDetailDTO;
import com.familyfinance.dto.PrepaymentRequest;
import com.familyfinance.dto.RateChangeRequest;
import com.familyfinance.dto.ReconcileRequest;
import com.familyfinance.dto.ReconcileResultDTO;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 004 US4 / T032: đổi lãi suất, sửa gốc mỗi kỳ, trả trước, đối chiếu. */
class LoanPrepaymentIT extends AbstractLedgerIT {

    @Autowired
    TransactionService transactionService;

    static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    static final LocalDate PREPAY = LocalDate.of(2026, 12, 10);

    private UUID fam;
    private UUID salary;

    private UUID setup(long funds) {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, funds, M));
        return newLoan();
    }

    private static InstallmentDTO inst(LoanDetailDTO d, int no) {
        return d.getInstallments().stream().filter(i -> i.getInstallmentNo() == no).findFirst().orElseThrow();
    }

    private PrepaymentRequest prepay(long amount, String mode) {
        PrepaymentRequest r = new PrepaymentRequest();
        r.setAmount(amount);
        r.setMode(mode);
        r.setAccountFrom(salary);
        r.setDate(PREPAY);
        r.setClosingMonth(M);
        r.setOwnerType("FAMILY");
        return r;
    }

    @Test
    void rateChange_splitsInterestAndKeepsHistory() {
        UUID loan = setup(1_000_000);
        RateChangeRequest r = new RateChangeRequest();
        r.setAnnualRate(new BigDecimal("6.5"));
        r.setEffectiveDate(PREPAY);
        r.setReason("Ngân hàng điều chỉnh lãi thả nổi");
        loanService.changeRate(loan, r);

        assertThat(loanService.suggestion(loan, LocalDate.of(2026, 12, 20)).getInterest()).isEqualTo(8_524_687L);
        assertThat(jdbc.queryForObject(
                "SELECT reason FROM loan_term_changes WHERE liability_id = ? AND kind = 'RATE' AND source = 'USER'",
                String.class, loan)).isEqualTo("Ngân hàng điều chỉnh lãi thả nổi");

        RateChangeRequest noReason = new RateChangeRequest();
        noReason.setAnnualRate(new BigDecimal("7"));
        noReason.setEffectiveDate(PREPAY);
        noReason.setReason(" ");
        assertThat(errorCode(() -> loanService.changeRate(loan, noReason))).isEqualTo("REASON_REQUIRED");
    }

    @Test
    void installmentPrincipalChange_appliesFromEffectiveDate() {
        UUID loan = setup(1_000_000);
        InstallmentPrincipalRequest r = new InstallmentPrincipalRequest();
        r.setInstallmentPrincipal(6_000_000L);
        r.setEffectiveDate(LocalDate.of(2026, 12, 1));
        r.setReason("Khớp lịch ngân hàng");
        loanService.changeInstallmentPrincipal(loan, r);

        LoanDetailDTO d = loanService.schedule(loan, TODAY);
        assertThat(inst(d, 6).getPrincipal()).isEqualTo(6_000_000L);
        assertThat(d.getTerms().getCurrentInstallmentPrincipal()).isEqualTo(6_000_000L);
    }

    @Test
    void prepaymentReduceInstallment_keepsMaturity() {
        UUID loan = setup(200_000_000);
        loanService.prepay(loan, prepay(100_000_000L, "REDUCE_INSTALLMENT"));

        assertThat(remaining(loan)).isEqualTo(1_874_810_000L);
        LoanDetailDTO d = loanService.schedule(loan, TODAY);
        assertThat(inst(d, 6).getPrincipal()).isEqualTo(4_783_000L);
        InstallmentDTO last = d.getInstallments().get(d.getInstallments().size() - 1);
        assertThat(last.getDueDate()).isEqualTo(LocalDate.of(2059, 7, 24));
        assertThat(last.getClosingBalance()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT value FROM loan_term_changes WHERE liability_id = ? AND source = 'PREPAYMENT'",
                BigDecimal.class, loan)).isEqualByComparingTo("4783000");
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void prepaymentShortenTerm_keepsInstallmentPrincipal() {
        UUID loan = setup(200_000_000);
        loanService.prepay(loan, prepay(100_000_000L, "SHORTEN_TERM"));

        LoanDetailDTO d = loanService.schedule(loan, TODAY);
        assertThat(remaining(loan)).isEqualTo(1_874_810_000L);
        assertThat(inst(d, 6).getPrincipal()).isEqualTo(5_038_000L);
        assertThat(d.getRemainingInstallments()).isLessThan(392);
        assertThat(d.getInstallments().get(d.getInstallments().size() - 1).getDueDate())
                .isBefore(LocalDate.of(2059, 7, 24));
    }

    @Test
    void prepaymentAboveRemaining_isOverpaid() {
        UUID loan = setup(2_100_000_000L);
        assertThat(errorCode(() -> loanService.prepay(loan, prepay(2_000_000_000L, "SHORTEN_TERM"))))
                .isEqualTo("LIABILITY_OVERPAID");
        assertThat(remaining(loan)).isEqualTo(1_974_810_000L);
    }

    @Test
    void reconcile_onlyWritesWhenConfirmed() {
        UUID loan = setup(1_000_000);
        ReconcileRequest r = new ReconcileRequest();
        r.setBankBalance(1_970_000_000L);
        ReconcileResultDTO preview = loanService.reconcile(loan, r);
        assertThat(preview.getDifference()).isEqualTo(-4_810_000L);
        assertThat(preview.isAdjusted()).isFalse();
        assertThat(remaining(loan)).isEqualTo(1_974_810_000L);

        r.setConfirmAdjustment(true);
        assertThat(errorCode(() -> loanService.reconcile(loan, r))).isEqualTo("REASON_REQUIRED");

        r.setReason("Theo sao kê ngân hàng 12/2026");
        assertThat(loanService.reconcile(loan, r).isAdjusted()).isTrue();
        assertThat(remaining(loan)).isEqualTo(1_970_000_000L);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM liability_movements WHERE liability_id = ? AND kind = 'MANUAL_ADJUST'",
                Integer.class, loan)).isEqualTo(1);
        assertLiabilitiesReconciled(fam);
    }
}
