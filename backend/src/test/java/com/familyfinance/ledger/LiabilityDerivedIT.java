package com.familyfinance.ledger;

import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.security.CustomUserDetails;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 003 US2 / T022: số nợ còn lại luôn tính ra từ lịch sử, mọi đường ghi đều tự phản ánh. */
class LiabilityDerivedIT extends AbstractLedgerIT {

    private static final String OCT = "2026-10";
    private static final String NOV = "2026-11";

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;


    @Test
    void voidFromGeneralTransactionList_restoresDebt() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, M));
        UUID debt = newLiability(fam, 10_000_000);

        TransactionResponse paid = liabilityService.pay(debt, payRequest(fam, cash, 2_000_000, M));
        assertThat(remaining(debt)).isEqualTo(8_000_000);

        tx.delete(paid.getId(), null);       // không qua màn hình nợ
        assertThat(remaining(debt)).isEqualTo(10_000_000);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void adjustInClosedMonth_reflectsDifference() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, OCT));
        UUID debt = newLiability(fam, 10_000_000);
        TransactionResponse paid = liabilityService.pay(debt, payRequest(fam, cash, 1_000_000, OCT));
        closing.close(null, OCT);
        assertThat(remaining(debt)).isEqualTo(9_000_000);

        TransactionRequest corrected = TxFactory.expense(cash, 1_500_000, NOV);
        corrected.setLiabilityId(debt);
        AdjustRequest req = new AdjustRequest();
        req.setReason("Trả nhầm số tiền");
        req.setClosingMonth(NOV);
        req.setReplacement(corrected);
        tx.adjust(paid.getId(), req);

        assertThat(remaining(debt)).isEqualTo(8_500_000);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void payOffAndVoid_togglesStatus_andOverpayIsRejected() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, M));
        UUID debt = newLiability(fam, 1_000_000);

        assertThatThrownBy(() -> liabilityService.pay(debt, payRequest(fam, cash, 1_200_000, M)))
                .hasStackTraceContaining("LIABILITY_OVERPAID");
        assertThat(remaining(debt)).isEqualTo(1_000_000);
        assertThat(balance(cash)).isEqualTo(5_000_000);

        TransactionResponse all = liabilityService.pay(debt, payRequest(fam, cash, 1_000_000, M));
        assertThat(remaining(debt)).isZero();
        assertThat(liabilityStatus(debt)).isEqualTo("PAID_OFF");

        liabilityService.deletePayment(all.getId(), null);
        assertThat(remaining(debt)).isEqualTo(1_000_000);
        assertThat(liabilityStatus(debt)).isEqualTo("ACTIVE");
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void concurrentPayments_cannotOverpay() throws Exception {
        UUID fam = newFamily();
        UUID user = newUser(fam);
        loginAs(user, fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, M));
        UUID debt = newLiability(fam, 1_000_000);
        CustomUserDetails principal = (CustomUserDetails) SecurityContextHolder.getContext()
                .getAuthentication().getPrincipal();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Callable<Boolean> pay = () -> {
                loginAs(principal.getId(), fam);
                try {
                    liabilityService.pay(debt, payRequest(fam, cash, 600_000, M));
                    return true;
                } catch (RuntimeException e) {
                    return false;
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            results.add(pool.submit(pay));
        }
        int ok = 0;
        for (Future<Boolean> f : results) {
            ok += f.get() ? 1 : 0;
        }
        pool.shutdown();

        assertThat(ok).isEqualTo(1);
        assertThat(remaining(debt)).isEqualTo(400_000);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void cacheCannotBeEditedDirectly() {
        UUID fam = newFamily();
        UUID debt = newLiability(fam, 1_000_000);
        assertThatThrownBy(() -> jdbc.update("UPDATE liabilities SET remaining_amount = 1 WHERE id = ?", debt))
                .hasStackTraceContaining("LIABILITY_READONLY");
        jdbc.update("UPDATE liabilities SET note = 'ghi chú' WHERE id = ?", debt);   // cột khác vẫn sửa được
        assertThat(cachedRemaining(debt)).isEqualTo(1_000_000);
    }
}
