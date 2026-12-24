package com.familyfinance.ledger;

import com.familyfinance.dto.ClosingPreviewDTO;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** SC-004 / T079: xem trước chốt tháng dưới 3 giây với 2.000 giao dịch/tháng. */
class MonthClosingPerfIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;

    @Test
    void previewOf2000TransactionsIsUnder3Seconds() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        tx.save(TxFactory.income(cash, 100_000_000, M));
        // 1.999 giao dịch còn lại ghi thẳng qua stored procedure để dựng dữ liệu nhanh
        jdbc.update("""
                DO $$
                BEGIN
                    FOR i IN 1..1999 LOOP
                        IF i %% 3 = 0 THEN
                            CALL sp_save_transaction(gen_random_uuid(), 'TRANSFER', 1000, '%1$s'::uuid, '%2$s'::uuid, 'perf',
                                                     DATE '2026-12-10', '2026-12', 'MANUAL', '%3$s'::uuid, 'FAMILY');
                        ELSE
                            CALL sp_save_transaction(gen_random_uuid(), 'EXPENSE', 1000, '%1$s'::uuid, NULL, 'perf',
                                                     DATE '2026-12-10', '2026-12', 'MANUAL', '%3$s'::uuid, 'FAMILY');
                        END IF;
                    END LOOP;
                END $$
                """.formatted(cash, fund, fam));

        closing.preview(M); // làm nóng
        long start = System.nanoTime();
        ClosingPreviewDTO p = closing.preview(M);
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.out.printf("SC-004: preview %s với 2000 giao dịch mất %d ms%n", M, ms);

        assertThat(p.getTotalIncome()).isEqualTo(100_000_000);
        assertThat(ms).isLessThan(3_000);
    }
}
