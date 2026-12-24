package com.familyfinance.ledger;

import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** US1 / T019: tạo -> sửa -> hủy chỉ chèn bút toán, số dư khớp sổ cái. */
class TransactionLedgerIT extends AbstractLedgerIT {

    @Autowired
    TransactionService service;

    @Test
    void createEditDelete_keepsFullHistory_andRestoresBalance() {
        UUID fam = newFamily();
        UUID user = newUser(fam);
        UUID cash = newAccount(fam, "CASH", "Chi tiêu chung");
        loginAs(user, fam);

        service.save(TxFactory.income(cash, 1_000_000, M));
        assertThat(balance(cash)).isEqualTo(1_000_000);

        TransactionResponse created = service.save(TxFactory.expense(cash, 100_000, M));
        assertThat(balance(cash)).isEqualTo(900_000);
        assertThat(created.getVersion()).isEqualTo(1);
        assertThat(created.getStatus()).isEqualTo(TransactionStatus.ACTIVE);

        TransactionResponse edited = service.save(TxFactory.edit(created, 120_000));
        assertThat(edited.getId()).isEqualTo(created.getId());
        assertThat(edited.getVersion()).isEqualTo(2);
        assertThat(edited.getAmount()).isEqualTo(120_000);
        assertThat(balance(cash)).isEqualTo(880_000);

        service.delete(created.getId(), null);
        Transaction voided = service.reload(created.getId());
        assertThat(voided.getStatus()).isEqualTo(TransactionStatus.VOIDED);
        assertThat(voided.getVersion()).isEqualTo(3);
        assertThat(voided.getVoidedBy()).isEqualTo(user);
        assertThat(balance(cash)).isEqualTo(1_000_000);

        assertThat(entryKinds(created.getId()))
                .containsExactly("ORIGINAL", "REVERSAL", "REPLACEMENT", "REVERSAL");
        assertThat(service.history(created.getId())).hasSize(4);
        assertReconciled(fam);

        // Bút toán gốc giữ nguyên số tiền ban đầu
        Long originalAmount = jdbc.queryForObject(
                "SELECT amount FROM ledger_entries WHERE transaction_id = ? AND kind = 'ORIGINAL'",
                Long.class, created.getId());
        assertThat(originalAmount).isEqualTo(100_000);

        // Danh sách hiệu lực không còn giao dịch đã hủy
        List<UUID> active = jdbc.queryForList(
                "SELECT id FROM transactions WHERE family_id = ? AND status = 'ACTIVE'", UUID.class, fam);
        assertThat(active).doesNotContain(created.getId());
    }
}
