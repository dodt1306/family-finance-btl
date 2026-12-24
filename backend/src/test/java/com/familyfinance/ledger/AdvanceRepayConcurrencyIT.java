package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.common.StoredProcedureErrors;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.dto.advance.AdvanceItemDTO;
import com.familyfinance.dto.advance.AdvanceRepayRequest;
import com.familyfinance.dto.advance.RepayLine;
import com.familyfinance.service.TransactionService;
import com.familyfinance.service.advance.AdvanceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** 011 T019: hai thành viên cùng hoàn đủ một khoản — chỉ một lần thành công, không hoàn quá (FR-014, SC-006). */
class AdvanceRepayConcurrencyIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    AdvanceService advances;

    @Test
    void twoMembersRepaySameItem_onlyOneSucceeds() throws Exception {
        UUID fam = newFamily();
        UUID alice = newUser(fam);
        UUID bob = newUser(fam);
        loginAs(alice, fam);
        UUID cash = newAccount(fam, "CASH", "Chi tiêu chung");
        UUID adv = newAccount(fam, "ADVANCE", "Bách Phong");
        tx.save(TxFactory.income(cash, 2_000_000, M));
        TransactionRequest e = TxFactory.expense(adv, 350_000, M);
        e.setDate(LocalDate.parse(M + "-12"));
        TransactionResponse k2 = tx.save(e);
        SecurityContextHolder.clearContext();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (UUID member : List.of(alice, bob)) {
            Callable<String> repay = () -> {
                loginAs(member, fam);
                try {
                    AdvanceRepayRequest r = new AdvanceRepayRequest();
                    r.setRequestId(UUID.randomUUID().toString());
                    r.setFromAccountId(cash);
                    r.setDate(LocalDate.parse(M + "-20"));
                    r.setLines(List.of(new RepayLine("TRANSACTION", k2.getId(), 350_000L)));
                    start.await();
                    tx.recordAdvanceRepay(adv, r);
                    return "OK";
                } catch (RuntimeException ex) {
                    for (Throwable c = ex; c != null; c = c.getCause()) {
                        if (c instanceof BusinessException b) {
                            return b.getCode();
                        }
                    }
                    return StoredProcedureErrors.code(ex).orElse(ex.toString());
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            results.add(pool.submit(repay));
        }
        start.countDown();
        List<String> outcomes = new ArrayList<>();
        for (Future<String> f : results) {
            outcomes.add(f.get());
        }
        pool.shutdown();

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "ADVANCE_ITEM_CHANGED");

        loginAs(alice, fam);
        AdvanceItemDTO item = advances.items(adv, "ALL").getItems().get(0);
        assertThat(item.getPaid()).isEqualTo(350_000);
        assertThat(item.getStatus()).isEqualTo("PAID");
        Integer repays = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE account_to = ? AND status = 'ACTIVE'", Integer.class, adv);
        assertThat(repays).isEqualTo(1);
        Long allocated = jdbc.queryForObject(
                "SELECT coalesce(sum(amount), 0) FROM advance_allocations WHERE item_transaction_id = ?", Long.class, k2.getId());
        assertThat(allocated).isEqualTo(350_000);
        assertThat(balance(adv)).isZero();
    }
}
