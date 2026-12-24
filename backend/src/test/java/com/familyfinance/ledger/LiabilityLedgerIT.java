package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.dto.PayLiabilityRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 003 US1 / T015: trả nợ đi qua cùng một cửa ghi (TransactionService) với mọi giao dịch. */
class LiabilityLedgerIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService transactionService;

    private int liabilityEntries(UUID liabilityId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM ledger_entries WHERE liability_id = ? AND kind = 'ORIGINAL'",
                Integer.class, liabilityId);
    }

    @Test
    void payResendEditDelete_allThroughTheSingleGate() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 20_000_000, M));
        UUID debt = newLiability(fam, 10_000_000);

        PayLiabilityRequest req = payRequest(fam, salary, 2_000_000, M);
        req.setRequestId("pay-1");
        TransactionResponse paid = liabilityService.pay(debt, req);
        assertThat(remaining(debt)).isEqualTo(8_000_000);
        assertThat(balance(salary)).isEqualTo(18_000_000);
        assertThat(cachedRemaining(debt)).isEqualTo(remaining(debt));

        // Gửi lại cùng yêu cầu: không ghi thêm, không trừ nợ lần hai
        liabilityService.pay(debt, req);
        assertThat(liabilityEntries(debt)).isEqualTo(1);
        assertThat(remaining(debt)).isEqualTo(8_000_000);

        // Sửa lên 2.500.000
        PayLiabilityRequest edit = payRequest(fam, salary, 2_500_000, M);
        edit.setTransactionId(paid.getId());
        edit.setExpectedVersion(paid.getVersion());
        TransactionResponse edited = liabilityService.updatePayment(debt, edit);
        assertThat(remaining(debt)).isEqualTo(7_500_000);

        // Phiên bản cũ -> xung đột
        PayLiabilityRequest stale = payRequest(fam, salary, 2_600_000, M);
        stale.setTransactionId(paid.getId());
        stale.setExpectedVersion(paid.getVersion());
        assertThatThrownBy(() -> liabilityService.updatePayment(debt, stale))
                .hasStackTraceContaining("TX_VERSION_CONFLICT");

        // Xóa: hoàn cả số dư lẫn số nợ
        liabilityService.deletePayment(edited.getId(), null);
        assertThat(remaining(debt)).isEqualTo(10_000_000);
        assertThat(balance(salary)).isEqualTo(20_000_000);
        assertThat(transactionService.reload(paid.getId()).getStatus()).isEqualTo(TransactionStatus.VOIDED);

        assertReconciled(fam);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void payIntoClosedMonth_isRejectedLikeAnyTransaction() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 5_000_000, M));
        UUID debt = newLiability(fam, 10_000_000);
        markClosed(fam, M);

        assertThatThrownBy(() -> liabilityService.pay(debt, payRequest(fam, salary, 1_000_000, M)))
                .hasStackTraceContaining("PERIOD_CLOSED");
        assertThat(remaining(debt)).isEqualTo(10_000_000);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void payingAnotherFamilysDebt_isRejected_andNothingIsWritten() {
        UUID other = newFamily();
        UUID foreignDebt = newLiability(other, 10_000_000);

        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 5_000_000, M));

        assertThatThrownBy(() -> liabilityService.pay(foreignDebt, payRequest(fam, salary, 1_000_000, M)))
                .hasStackTraceContaining("TX_FAMILY_MISMATCH");
        assertThat(remaining(foreignDebt)).isEqualTo(10_000_000);
        assertThat(liabilityEntries(foreignDebt)).isZero();
        assertThat(balance(salary)).isEqualTo(5_000_000);
    }
}
