package com.familyfinance.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 010 T033: script 010 trên dữ liệu dump (data-model §1, §5; quickstart "Chuẩn bị #3"). */
class AuthMigrationIT extends AbstractLedgerIT {

    @BeforeEach
    void dump() throws Exception {
        loadDumpOnce();
        // Dump nạp sau 010 (INSERT không có cột mới): chạy lại 010 hai lần như trên DB thật.
        runSqlScript("010_auth_family.sql");
        runSqlScript("010_auth_family.sql");
    }

    @Test
    void dumpUsersMigrated() {
        List<Map<String, Object>> users = jdbc.queryForList("""
                SELECT username, display_name, role, family_joined_at FROM users
                WHERE family_id = ? ORDER BY username""", DUMP_FAMILY);
        assertThat(users).extracting(u -> u.get("username")).contains("admin", "dodt", "test1");
        for (Map<String, Object> u : users) {
            if (List.of("admin", "dodt", "test1").contains(u.get("username"))) {
                assertThat(u.get("display_name")).isEqualTo(u.get("username"));
                assertThat(u.get("family_joined_at")).isNotNull();
            }
        }
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE username = 'admin'", String.class))
                .isEqualTo("ADMIN");
    }

    @Test
    void migrationJoinActivitiesNotDuplicated() {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM family_activities a JOIN users u ON u.id = a.target_user_id
                WHERE a.family_id = ? AND a.type = 'MEMBER_JOINED' AND a.details->>'via' = 'MIGRATION'
                  AND u.username IN ('admin', 'dodt', 'test1')""", Integer.class, DUMP_FAMILY);
        assertThat(n).isEqualTo(3);
    }

    @Test
    void familyForeignKeyIsRestrict() {
        String type = jdbc.queryForObject(
                "SELECT confdeltype::text FROM pg_constraint WHERE conname = 'fk_users_family'", String.class);
        assertThat(type).isEqualTo("r");
    }

    @Test
    void familyWithoutRoleIsRejected() {
        UUID family = newFamily();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO users (id, username, password, family_id) VALUES (?, ?, 'x', ?)",
                UUID.randomUUID(), "x-" + UUID.randomUUID(), family))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_users_family_role");
    }

    @Test
    void duplicateGateStopsScript() throws Exception {
        String script = Files.readString(Path.of("..").toAbsolutePath().normalize()
                .resolve("backend/sql/010_auth_family.sql"), StandardCharsets.UTF_8);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) c -> {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.execute("DROP INDEX uq_users_username_lower");
                st.execute("INSERT INTO users (id, username, password, email) VALUES (gen_random_uuid(), 'Dup-"
                        + suffix + "', 'x', NULL), (gen_random_uuid(), 'dup-" + suffix + "', 'x', NULL)");
                assertThatThrownBy(() -> st.execute(script))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("Trùng");
            } finally {
                c.rollback();
                c.setAutoCommit(auto);
            }
            return null;
        });
        Integer idx = jdbc.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE indexname = 'uq_users_username_lower'", Integer.class);
        assertThat(idx).isEqualTo(1);
    }

    @SuppressWarnings("unused")
    private static void unused(Connection c) {
    }
}
