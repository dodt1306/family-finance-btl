package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.dto.PayLiabilityRequest;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** US1 / T021: xóa khoản trả nợ phải hoàn cả số dư tài khoản lẫn số nợ còn lại. */
class LiabilityDeleteIT extends AbstractLedgerIT {

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService transactionService;

    @Test
    void deletePayment_restoresAccountAndLiability() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 5_000_000, M));

        UUID liability = newLiability(fam, 10_000_000);

        PayLiabilityRequest req = new PayLiabilityRequest();
        req.setFamilyId(fam);
        req.setAccountFrom(salary);
        req.setAmount(2_000_000L);
        req.setDate(D);
        req.setClosingMonth(M);
        req.setOwnerType("FAMILY");
        req.setType("EXPENSE");
        req.setNote("Trả nợ");

        TransactionResponse paid = liabilityService.pay(liability, req);
        assertThat(balance(salary)).isEqualTo(3_000_000);
        assertThat(remaining(liability)).isEqualTo(8_000_000);

        liabilityService.deletePayment(paid.getId(), null);

        assertThat(balance(salary)).isEqualTo(5_000_000);
        assertThat(remaining(liability)).isEqualTo(10_000_000);
        assertThat(transactionService.reload(paid.getId()).getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertReconciled(fam);
    }

    /** T088 / FR-022: không được trả nợ vào khoản nợ của gia đình khác. */
    @Test
    void payingAnotherFamilysLiability_isRejected() {
        UUID other = newFamily();
        UUID foreignLiability = newLiability(other, 10_000_000);

        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID salary = newAccount(fam, "SALARY", "Lương");
        transactionService.save(TxFactory.income(salary, 5_000_000, M));

        assertThatThrownBy(() -> liabilityService.pay(foreignLiability, payRequest(fam, salary, 2_000_000, M)))
                // 003: kiểm tra family của khoản nợ nằm trong DB (trigger sổ cái), cùng transaction
                .hasStackTraceContaining("TX_FAMILY_MISMATCH");

        assertThat(remaining(foreignLiability)).isEqualTo(10_000_000);
        assertThat(balance(salary)).isEqualTo(5_000_000);
        assertReconciled(fam);
    }

}
