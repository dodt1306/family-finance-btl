package com.familyfinance.ledger;

import com.familyfinance.dto.AttachLoanTermsRequest;
import com.familyfinance.dto.CreateLoanRequest;
import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.LiabilityResponse;
import com.familyfinance.dto.LoanDetailDTO;
import com.familyfinance.service.LiabilityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 004 US1 / T016: khai báo khoản vay, bổ sung điều khoản, lịch trả. */
class LoanLifecycleIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    private AttachLoanTermsRequest attach(String contractNo, long currentBalance) {
        CreateLoanRequest s = sampleLoan(contractNo);
        AttachLoanTermsRequest r = new AttachLoanTermsRequest();
        r.setContractNo(s.getContractNo());
        r.setLender(s.getLender());
        r.setLoanAmount(s.getLoanAmount());
        r.setAnnualRate(s.getAnnualRate());
        r.setLoanDate(s.getLoanDate());
        r.setMaturityDate(s.getMaturityDate());
        r.setPaymentDay(s.getPaymentDay());
        r.setCurrentBalance(currentBalance);
        r.setLastPaidDueDate(s.getLastPaidDueDate());
        return r;
    }

    @Test
    void createInProgressLoan_scheduleMatchesBank() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID house = newLiability(fam, 500_000_000);

        UUID loan = newLoan();
        assertThat(remaining(loan)).isEqualTo(1_974_810_000L);

        LoanDetailDTO d = loanService.schedule(loan, LocalDate.of(2026, 12, 2));
        assertThat(d.getRemaining()).isEqualTo(1_974_810_000L);
        assertThat(d.getAccruedInterest()).isEqualTo(1_800_594L);
        assertThat(d.getAccruedDays()).isEqualTo(8);
        assertThat(d.getRemainingInstallments()).isEqualTo(392);
        assertThat(d.getTerms().getCurrentRate()).isEqualByComparingTo("4.16");
        assertThat(d.getTerms().getCurrentInstallmentPrincipal()).isEqualTo(5_038_000L);
        assertThat(d.getTermChanges()).hasSize(2);

        InstallmentDTO next = d.getInstallments().stream()
                .filter(i -> !"PAID_BEFORE_TRACKING".equals(i.getStatus())).findFirst().orElseThrow();
        assertThat(next.getInstallmentNo()).isEqualTo(6);
        assertThat(next.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(next.getTotal()).isEqualTo(11_790_227L);
        assertThat(next.getStatus()).isEqualTo("UPCOMING");
        assertThat(d.getInstallments()).filteredOn(i -> !i.getDueDate().isAfter(LocalDate.of(2026, 11, 24)))
                .hasSize(5).allMatch(i -> "PAID_BEFORE_TRACKING".equals(i.getStatus()));

        // Khoản nợ có sẵn khác không đổi; danh sách khoản nợ có cờ hasLoanTerms.
        assertThat(remaining(house)).isEqualTo(500_000_000L);
        assertThat(liabilityService.listForCurrentFamily())
                .extracting(LiabilityResponse::getId, LiabilityResponse::isHasLoanTerms)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(house, false),
                        org.assertj.core.groups.Tuple.tuple(loan, true));
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void attachTermsToExistingDebt_requiresConfirmedAdjustment() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID debt = newLiability(fam, 1_980_000_000L);

        AttachLoanTermsRequest req = attach("HD-ATTACH", 1_974_810_000L);
        assertThat(errorCode(() -> loanService.attachTerms(debt, req))).isEqualTo("ADJUSTMENT_CONFIRM_REQUIRED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loan_terms WHERE liability_id = ?", Integer.class, debt))
                .isZero();
        assertThat(remaining(debt)).isEqualTo(1_980_000_000L);

        req.setConfirmAdjustment(true);
        req.setReason("Khớp dư nợ ngân hàng");
        LoanDetailDTO d = loanService.attachTerms(debt, req);
        assertThat(remaining(debt)).isEqualTo(1_974_810_000L);
        assertThat(d.getRemaining()).isEqualTo(1_974_810_000L);
        assertThat(jdbc.queryForObject(
                "SELECT amount FROM liability_movements WHERE liability_id = ? AND kind = 'MANUAL_ADJUST'",
                Long.class, debt)).isEqualTo(-5_190_000L);
        // Điều chỉnh trước khi khai báo không làm lịch lệch lần nữa.
        assertThat(loanService.schedule(debt, LocalDate.of(2026, 12, 2)).getInstallments().stream()
                .filter(i -> i.getInstallmentNo() == 6).findFirst().orElseThrow().getTotal()).isEqualTo(11_790_227L);

        // Bổ sung lần hai: đã có điều khoản.
        assertThat(errorCode(() -> loanService.attachTerms(debt, attach("HD-OTHER", 1_974_810_000L))))
                .isEqualTo("LOAN_TERMS_EXISTS");
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void invalidOrDuplicateTerms_areRejectedWithoutSideEffects() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        loanService.createLoan(sampleLoan("DUP-1"));
        int before = jdbc.queryForObject("SELECT count(*) FROM liabilities WHERE family_id = ?", Integer.class, fam);

        assertThat(errorCode(() -> loanService.createLoan(sampleLoan("DUP-1")))).isEqualTo("LOAN_TERMS_EXISTS");

        CreateLoanRequest bad = sampleLoan("BAD-1");
        bad.setMaturityDate(bad.getLoanDate());
        assertThat(errorCode(() -> loanService.createLoan(bad))).isEqualTo("LOAN_TERMS_INVALID");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM liabilities WHERE family_id = ?", Integer.class, fam))
                .isEqualTo(before);
    }

    @Test
    void otherFamilyDebt_isRejected() {
        UUID other = newFamily();
        UUID foreign = newLiability(other, 100_000_000L);
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        assertThat(errorCode(() -> loanService.attachTerms(foreign, attach("X-1", 100_000_000L))))
                .isEqualTo("TX_FAMILY_MISMATCH");
        assertThat(errorCode(() -> loanService.schedule(foreign, LocalDate.of(2026, 12, 1))))
                .isEqualTo("TX_FAMILY_MISMATCH");
    }

    @Test
    void loanAmountAndDates_areImmutable() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID loan = newLoan();

        assertThat(errorCode(() -> jdbc.update("UPDATE loan_terms SET loan_amount = 1 WHERE liability_id = ?", loan)))
                .isEqualTo("LEDGER_IMMUTABLE");
        assertThat(errorCode(() -> jdbc.update("DELETE FROM loan_term_changes WHERE liability_id = ?", loan)))
                .isEqualTo("LEDGER_IMMUTABLE");
        jdbc.update("UPDATE loan_terms SET lender = 'CN HOAN KIEM' WHERE liability_id = ?", loan);
        assertThat(jdbc.queryForObject("SELECT lender FROM loan_terms WHERE liability_id = ?", String.class, loan))
                .isEqualTo("CN HOAN KIEM");
        assertThat(jdbc.queryForObject("SELECT value FROM loan_term_changes WHERE liability_id = ? AND kind = 'RATE'",
                BigDecimal.class, loan)).isEqualByComparingTo("4.16");
    }
}
