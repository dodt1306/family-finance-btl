package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.DebtSource;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.dto.RecurringItemDTO;
import com.familyfinance.dto.RecurringItemRequest;
import com.familyfinance.service.RecurringItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 005 US1 / T017: cấu hình mục cố định. */
class RecurringItemIT extends AbstractLedgerIT {

    @Autowired
    RecurringItemService service;

    private UUID fam;
    private UUID salary;

    private void setup() {
        fam = newFamily();
        loginAs(newUser(fam), fam);
        salary = newAccount(fam, "SALARY", "Lương");
    }

    private RecurringItemRequest salaryReq(List<Long> amounts) {
        RecurringItemRequest r = new RecurringItemRequest();
        r.setName("Lương chồng");
        r.setKind(RecurringKind.INCOME);
        r.setOwnerType(OwnerType.FAMILY);
        r.setAccountTo(salary);
        r.setPatternType(RecurringPatternType.CYCLIC);
        r.setStartMonth("2026-10");
        r.setCycleAmounts(amounts);
        r.setSuggestionDay(5);
        return r;
    }

    private int patternRows(UUID itemId) {
        return jdbc.queryForObject("SELECT count(*) FROM recurring_amount_patterns WHERE recurring_item_id = ?",
                Integer.class, itemId);
    }

    @Test
    void createCyclicSalary_readBackInOrder() {
        setup();
        RecurringItemDTO created = service.create(salaryReq(List.of(40_000_000L, 42_000_000L, 38_000_000L)));

        RecurringItemDTO read = service.list(false).stream()
                .filter(i -> i.getId().equals(created.getId())).findFirst().orElseThrow();
        assertThat(read.getCycleAmounts()).containsExactly(40_000_000L, 42_000_000L, 38_000_000L);
        assertThat(read.getKind()).isEqualTo(RecurringKind.INCOME);
        assertThat(read.getSuggestionDay()).isEqualTo(5);
        assertThat(read.isInvalid()).isFalse();
        // Tháng hiện tại theo chu kỳ bắt đầu 2026-10.
        String current = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toString();
        long offset = java.time.temporal.ChronoUnit.MONTHS.between(
                java.time.YearMonth.of(2026, 10), java.time.YearMonth.parse(current));
        long[] amounts = {40_000_000L, 42_000_000L, 38_000_000L};
        if (offset >= 0) {
            assertThat(read.getCurrentMonthAmount()).isEqualTo(amounts[(int) (offset % 3)]);
        }
    }

    @Test
    void invalidInputs_areRejectedWithCodes() {
        setup();
        assertThat(errorCode(() -> service.create(salaryReq(List.of(40_000_000L)))))
                .isEqualTo("RECURRING_INVALID_PATTERN");
        assertThat(errorCode(() -> service.create(salaryReq(List.of(40_000_000L, 0L)))))
                .isEqualTo("RECURRING_INVALID_PATTERN");

        RecurringItemRequest noAccount = salaryReq(List.of(1L, 2L));
        noAccount.setAccountTo(null);
        assertThat(errorCode(() -> service.create(noAccount))).isEqualTo("RECURRING_INVALID_TARGET");

        // Khoản vay có lịch (004): không được tạo mục trả nợ (FR-025).
        UUID loan = newLoan();
        RecurringItemRequest debt = salaryReq(List.of(1L, 2L));
        debt.setKind(RecurringKind.DEBT);
        debt.setDebtSource(DebtSource.ACCOUNT);
        debt.setAccountFrom(salary);
        debt.setLiabilityId(loan);
        assertThat(errorCode(() -> service.create(debt))).isEqualTo("RECURRING_LOAN_NOT_ALLOWED");

        // Khoản nợ thường thì được.
        UUID plainDebt = newLiability(fam, 10_000_000);
        debt.setLiabilityId(plainDebt);
        assertThat(service.create(debt).getKind()).isEqualTo(RecurringKind.DEBT);
    }

    @Test
    void update_checksVersion_andReplacesCycle() {
        setup();
        RecurringItemDTO created = service.create(salaryReq(List.of(40_000_000L, 42_000_000L, 38_000_000L)));

        RecurringItemRequest edit = salaryReq(List.of(41_000_000L, 43_000_000L));
        edit.setVersion(created.getVersion());
        RecurringItemDTO updated = service.update(created.getId(), edit);
        assertThat(updated.getCycleAmounts()).containsExactly(41_000_000L, 43_000_000L);
        assertThat(patternRows(created.getId())).isEqualTo(2);

        RecurringItemRequest stale = salaryReq(List.of(1L, 2L));
        stale.setVersion(created.getVersion());
        assertThat(errorCode(() -> service.update(created.getId(), stale))).isEqualTo("RECURRING_VERSION_CONFLICT");
    }

    @Test
    void delete_hardWithoutTransactions_archiveWithTransactions() {
        setup();
        RecurringItemDTO a = service.create(salaryReq(List.of(1L, 2L)));
        assertThat(service.delete(a.getId()).getResult()).isEqualTo("DELETED");
        assertThat(patternRows(a.getId())).isZero();

        RecurringItemDTO b = service.create(salaryReq(List.of(1L, 2L)));
        UUID tx = UUID.randomUUID();
        // Giao dịch cũ do scheduler ghi (có recurring_item_id): tạo qua cửa ghi chung.
        var req = TxFactory.income(salary, 1_000_000, M);
        req.setId(tx);
        req.setRecurringItemId(b.getId());
        req.setSource(com.familyfinance.domain.enumtype.TransactionSource.RECURRING);
        transactionService.save(req);

        assertThat(service.delete(b.getId()).getResult()).isEqualTo("ARCHIVED");
        assertThat(service.list(false)).noneMatch(i -> i.getId().equals(b.getId()));
        assertThat(service.list(true)).anyMatch(i -> i.getId().equals(b.getId()) && i.isArchived());
        assertThat(jdbc.queryForObject("SELECT status FROM transactions WHERE id = ?", String.class, tx))
                .isEqualTo("ACTIVE");
    }

    @Test
    void otherFamily_cannotSeeItem() {
        setup();
        RecurringItemDTO mine = service.create(salaryReq(List.of(1L, 2L)));
        UUID other = newFamily();
        loginAs(newUser(other), other);
        assertThat(service.list(true)).isEmpty();
        assertThat(errorCode(() -> service.pause(mine.getId()))).isEqualTo("RECURRING_NOT_FOUND");
    }

    @Autowired
    com.familyfinance.service.TransactionService transactionService;
}
