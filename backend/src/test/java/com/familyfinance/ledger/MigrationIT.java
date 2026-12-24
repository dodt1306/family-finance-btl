package com.familyfinance.ledger;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** US5 / T052, T074: chuyển dữ liệu cũ vào sổ cái, số dư không đổi, chạy lại không ghi thêm. */
class MigrationIT extends AbstractLedgerIT {

    @Test
    void legacyRows_becomeOriginalEntries_balancesUnchanged_rerunIsNoop() {
        UUID fam = newFamily();
        UUID cash = newAccount(fam, "CASH", "Chung");
        UUID fund = newAccount(fam, "FUND", "Quỹ");
        // Dữ liệu kiểu cũ: ghi thẳng bảng (không qua SP), số dư cache lệch lịch sử
        forceLegacyBalance(cash, 700);
        forceLegacyBalance(fund, -80);
        UUID inc = legacyTx(fam, "INCOME", 1_000, null, cash);
        UUID exp = legacyTx(fam, "EXPENSE", 200, cash, cash);       // chi khai cả nguồn lẫn đích
        legacyTx(fam, "EXPENSE", 80, fund, null);

        runMigration();

        assertThat(balance(cash)).isEqualTo(700);
        assertThat(balance(fund)).isEqualTo(-80);
        assertReconciled(fam);
        assertThat(entryKinds(inc)).containsExactly("ORIGINAL");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM ledger_lines l JOIN ledger_entries e ON e.id = l.entry_id WHERE e.transaction_id = ?",
                Integer.class, exp)).isEqualTo(1);
        // cash: lịch sử 1000 - 200 = 800, đang lưu 700 -> OPENING -100; quỹ khớp (-80)
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM ledger_entries WHERE family_id = ? AND kind = 'OPENING'", Integer.class, fam))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM accounting_periods WHERE family_id = ? AND month = '2026-03' AND status = 'OPEN'",
                Integer.class, fam)).isEqualTo(1);

        long entries = countEntries(fam);
        runMigration();
        assertThat(countEntries(fam)).isEqualTo(entries);
    }

    @Test
    void legacySample_balancesUnchanged() throws Exception {
        loadDumpOnce();

        Map<UUID, Long> before = balances(DUMP_FAMILY);
        Integer txCount = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE family_id = ?", Integer.class, DUMP_FAMILY);

        runMigration();

        assertThat(balances(DUMP_FAMILY)).isEqualTo(before);
        assertReconciled(DUMP_FAMILY);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM ledger_entries WHERE family_id = ? AND kind = 'ORIGINAL'", Integer.class, DUMP_FAMILY))
                .isEqualTo(txCount);

        long entries = countEntries(DUMP_FAMILY);
        runMigration();
        assertThat(countEntries(DUMP_FAMILY)).isEqualTo(entries);
    }

    private UUID legacyTx(UUID fam, String type, long amount, UUID from, UUID to) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO transactions (id, family_id, date, closing_month, type, amount, account_from, account_to, "
                        + "owner_type, source, note) VALUES (?, ?, DATE '2026-03-06', '2026-03', ?, ?, ?, ?, 'FAMILY', 'MANUAL', 'cũ')",
                id, fam, type, amount, from, to);
        return id;
    }

    private void runMigration() {
        try {
            Path script = Path.of("..").toAbsolutePath().normalize().resolve("backend/sql/002_ledger_migration.sql");
            jdbc.execute(Files.readString(script, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Không chạy được 002_ledger_migration.sql", e);
        }
    }

    private long countEntries(UUID fam) {
        return jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE family_id = ?", Long.class, fam);
    }

    private Map<UUID, Long> balances(UUID fam) {
        return jdbc.queryForList("SELECT id, balance FROM accounts WHERE family_id = ?", fam).stream()
                .collect(Collectors.toMap(r -> (UUID) r.get("id"), r -> ((Number) r.get("balance")).longValue()));
    }
}
