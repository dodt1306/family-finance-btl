package com.familyfinance.ledger;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** 003 US4 / T034: dựng lịch sử cho khoản nợ cũ, giữ nguyên số còn lại; tiến độ theo tháng. */
class LiabilityMigrationIT extends AbstractLedgerIT {

    @org.springframework.beans.factory.annotation.Autowired
    com.familyfinance.service.LiabilityService liabilityService;

    @org.springframework.beans.factory.annotation.Autowired
    com.familyfinance.service.TransactionService transactionService;

    /** Khoản nợ kiểu cũ: chèn thẳng (INSERT không bị chặn), cache tùy ý, chưa có biến động. */
    private UUID legacyLiability(UUID fam, long principal, long storedRemaining) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO liabilities (id, family_id, name, creditor_type, principal_amount, remaining_amount, "
                + "start_date, status) VALUES (?, ?, 'Nợ cũ', 'BANK', ?, ?, DATE '2026-01-01', 'ACTIVE')",
                id, fam, principal, storedRemaining);
        return id;
    }

    /** Trả nợ cũ đã có trong sổ cái (từ migration 002): chèn bỏ qua trigger như dữ liệu trước 003. */
    private void legacyPayment(UUID fam, UUID debt, long amount, String month) {
        jdbc.execute("SET session_replication_role = replica;\n"
                + "INSERT INTO ledger_entries (id, family_id, transaction_id, transaction_version, kind, type, date, "
                + "closing_month, amount, liability_id, source) VALUES ('" + UUID.randomUUID() + "', '" + fam + "', '"
                + UUID.randomUUID() + "', 1, 'ORIGINAL', 'EXPENSE', DATE '" + month + "-05', '" + month + "', "
                + amount + ", '" + debt + "', 'MANUAL');\n"
                + "SET session_replication_role = origin;");
    }

    private long movement(UUID debt, String kind) {
        return jdbc.queryForObject(
                "SELECT coalesce(sum(amount), 0) FROM liability_movements WHERE liability_id = ? AND kind = ?",
                Long.class, debt, kind);
    }

    private long countMovements(UUID debt) {
        return jdbc.queryForObject("SELECT count(*) FROM liability_movements WHERE liability_id = ?", Long.class, debt);
    }

    @Test
    void legacyDebt_keepsStoredRemaining_rerunIsNoop() {
        UUID fam = newFamily();
        UUID debt = legacyLiability(fam, 10_000_000, 7_000_000);
        Integer order = newOrder(fam, 500_000, java.time.LocalDate.of(2026, 3, 2));
        jdbc.update("UPDATE orders SET liabilities_id = ? WHERE id = ?", debt, order);
        legacyPayment(fam, debt, 2_500_000, "2026-02");
        UUID paidOff = legacyLiability(fam, 2_000_000, 0);
        legacyPayment(fam, paidOff, 2_000_000, "2026-02");

        runSqlScript("003_liability_migration.sql");

        assertThat(movement(debt, "INITIAL_PRINCIPAL")).isEqualTo(9_500_000);
        assertThat(movement(debt, "ORDER_ATTACH")).isEqualTo(500_000);
        assertThat(movement(debt, "MIGRATION_ADJUST")).isEqualTo(-500_000);
        assertThat(remaining(debt)).isEqualTo(7_000_000);
        assertThat(cachedRemaining(debt)).isEqualTo(7_000_000);
        assertThat(liabilityStatus(paidOff)).isEqualTo("PAID_OFF");
        assertLiabilitiesReconciled(fam);

        long before = countMovements(debt);
        runSqlScript("003_liability_migration.sql");
        assertThat(countMovements(debt)).isEqualTo(before);
    }

    /** T048: khoản nợ chưa chuyển đổi bị chặn ghi, cache cũ không bị ghi đè. */
    @Test
    void notMigratedDebt_rejectsWrites_andKeepsCache() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        transactionService.save(TxFactory.income(cash, 5_000_000, M));
        UUID debt = legacyLiability(fam, 15_000_000, 4_000_000);
        Integer order = newOrder(fam, 300_000, java.time.LocalDate.of(2026, 11, 2));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> liabilityService.attachMultiple(debt, List.of(order)))
                .hasStackTraceContaining("LEDGER_MISSING");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> liabilityService.pay(debt, payRequest(fam, cash, 1_000_000, M)))
                .hasStackTraceContaining("LEDGER_MISSING");
        assertThat(cachedRemaining(debt)).isEqualTo(4_000_000);
        assertThat(balance(cash)).isEqualTo(5_000_000);

        runSqlScript("003_liability_migration.sql");
        assertThat(remaining(debt)).isEqualTo(4_000_000);
        liabilityService.attachMultiple(debt, List.of(order));                // sẵn sàng: gắn được
        assertThat(remaining(debt)).isEqualTo(4_300_000);
        assertLiabilitiesReconciled(fam);
    }

    /**
     * T048: tình huống thật — khoản nợ đã bị gắn đơn bằng bản 003 cũ trước khi chuyển đổi, cache đã bị
     * ghi đè (số âm). Chuyển đổi dừng vì thiếu số liệu gốc; nhập số liệu gốc từ bản sao lưu rồi chạy
     * lại thì số còn lại = số trước 003 + các đơn gắn sau triển khai.
     */
    @Test
    void debtTouchedBeforeMigration_needsManualBaseline() {
        UUID fam = newFamily();
        UUID debt = legacyLiability(fam, 15_000_000, 4_000_000);
        legacyPayment(fam, debt, 30_000_000, "2026-10");
        Integer before003 = newOrder(fam, 1_000_000, java.time.LocalDate.of(2026, 4, 9));
        jdbc.update("UPDATE orders SET liabilities_id = ? WHERE id = ?", debt, before003);
        Integer after003 = newOrder(fam, 700_000, java.time.LocalDate.of(2026, 11, 10));
        jdbc.update("UPDATE orders SET liabilities_id = ? WHERE id = ?", debt, after003);
        // Bản 003 cũ: biến động gắn đơn được ghi và cache bị ghi đè thành giá trị tính ra (âm)
        jdbc.execute("SET session_replication_role = replica;\n"
                + "INSERT INTO liability_movements (family_id, liability_id, kind, amount, effective_month, order_id, source) "
                + "VALUES ('" + fam + "', '" + debt + "', 'ORDER_ATTACH', 700000, '2026-11', " + after003 + ", 'MANUAL');\n"
                + "UPDATE liabilities SET principal_amount = 700000, remaining_amount = -29300000 WHERE id = '" + debt + "';\n"
                + "SET session_replication_role = origin;");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runSqlScript("003_liability_migration.sql"))
                .hasStackTraceContaining("LIABILITY_BASELINE_MISSING");
        assertThat(countMovements(debt)).isEqualTo(1);                       // không ghi gì

        jdbc.update("INSERT INTO liability_baseline (liability_id, principal_amount, remaining_amount, source) "
                + "VALUES (?, 15000000, 4000000, 'MANUAL')", debt);
        runSqlScript("003_liability_migration.sql");

        assertThat(movement(debt, "ORDER_ATTACH")).isEqualTo(1_700_000);    // 1 đơn cũ + 1 đơn sau 003
        assertThat(movement(debt, "INITIAL_PRINCIPAL")).isEqualTo(14_000_000);
        assertThat(remaining(debt)).isEqualTo(4_000_000 + 700_000);
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void progress_showsRemainingAtEachMonthEnd() {
        UUID fam = newFamily();
        UUID debt = legacyLiability(fam, 3_000_000, 1_500_000);
        legacyPayment(fam, debt, 500_000, "2026-02");
        legacyPayment(fam, debt, 1_000_000, "2026-03");
        runSqlScript("003_liability_migration.sql");

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT month, paid, remaining FROM fn_liability_progress(?, '2026-01', '2026-03')", debt);
        assertThat(rows).extracting(r -> ((Number) r.get("remaining")).longValue())
                .containsExactly(3_000_000L, 2_500_000L, 1_500_000L);
        assertThat(rows).extracting(r -> ((Number) r.get("paid")).longValue())
                .containsExactly(0L, 500_000L, 1_000_000L);
    }

    @Test
    void legacySample_remainingUnchanged() throws Exception {
        loadDumpOnce();
        runSqlScript("002_ledger_migration.sql");
        Map<UUID, Long> before = jdbc.queryForList(
                        "SELECT id, remaining_amount FROM liabilities WHERE family_id = ?", DUMP_FAMILY).stream()
                .collect(Collectors.toMap(r -> (UUID) r.get("id"), r -> ((Number) r.get("remaining_amount")).longValue()));

        runSqlScript("003_liability_migration.sql");

        for (Map.Entry<UUID, Long> e : before.entrySet()) {
            assertThat(remaining(e.getKey())).as("khoản nợ %s", e.getKey()).isEqualTo(e.getValue());
        }
        assertLiabilitiesReconciled(DUMP_FAMILY);
    }
}
