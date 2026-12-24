package com.familyfinance.ledger;

import com.familyfinance.dto.ClosingDTO;
import com.familyfinance.dto.ReopenResultDTO;
import com.familyfinance.service.MonthClosingService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** US3 / T041: chỉ mở lại tháng chốt muộn nhất, có lý do, giữ vết bản chốt cũ. */
class MonthReopenIT extends AbstractLedgerIT {

    @Autowired
    TransactionService tx;

    @Autowired
    MonthClosingService closing;

    @Test
    void reopen_onlyLatest_withReason_keepsSupersededCopy() {
        UUID fam = newFamily();
        UUID user = newUser(fam);
        loginAs(user, fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 1_000, "2026-10"));
        tx.save(TxFactory.income(cash, 500, "2026-11"));
        closing.close(null, "2026-10");
        closing.close(null, "2026-11");

        assertThatThrownBy(() -> closing.reopen("2026-10", "nhập sai")).hasStackTraceContaining("REOPEN_NOT_LATEST");
        assertThatThrownBy(() -> closing.reopen("2026-11", "  ")).hasStackTraceContaining("REASON_REQUIRED");
        assertThatThrownBy(() -> closing.reopen("2026-12", "chưa chốt")).hasStackTraceContaining("MONTH_NOT_CLOSED");

        ReopenResultDTO r = closing.reopen("2026-11", "Quên ghi một khoản thu");
        assertThat(r.getPeriodStatus()).isEqualTo("OPEN");
        assertThat(r.getSupersededClosingId()).isNotNull();

        Map<String, Object> old = jdbc.queryForMap(
                "SELECT status, closed, superseded_by, superseded_at, superseded_reason FROM monthly_closing WHERE id = ?",
                r.getSupersededClosingId());
        assertThat(old.get("status")).isEqualTo("SUPERSEDED");
        assertThat(old.get("closed")).isEqualTo(false);
        assertThat(old.get("superseded_by")).isEqualTo(user);
        assertThat(old.get("superseded_at")).isNotNull();
        assertThat(old.get("superseded_reason")).isEqualTo("Quên ghi một khoản thu");

        // Tháng mở lại ghi được, rồi chốt lại: 1 ACTIVE + 1 SUPERSEDED
        tx.save(TxFactory.income(cash, 200, "2026-11"));
        ClosingDTO again = closing.close(null, "2026-11");
        assertThat(again.getResult()).isEqualTo(1_000 + 500 + 200);
        assertThat(again.getHistory()).hasSize(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM monthly_closing WHERE family_id = ? AND month = '2026-11' AND status = 'ACTIVE'",
                Integer.class, fam)).isEqualTo(1);
        assertThat(closing.getClosing("2026-11").getHistory()).hasSize(1);
    }
}
