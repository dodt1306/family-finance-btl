package com.familyfinance.ledger;

import com.familyfinance.domain.entity.Family;
import com.familyfinance.domain.entity.User;
import com.familyfinance.dto.PayLiabilityRequest;
import com.familyfinance.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Nền cho test tích hợp sổ cái: PostgreSQL thật (Testcontainers), schema finance1 nạp từ
 * backend/sql/000_full_schema.sql, rồi chạy lại 002 ... 013 (các script phải chạy lại được). Bỏ qua khi máy không có Docker.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractLedgerIT {

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("finance")
            .withUsername("test")
            .withPassword("test");

    static {
        if (org.testcontainers.DockerClientFactory.instance().isDockerAvailable()) {
            PG.start();
            loadSchema();
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl() + "&currentSchema=finance1");
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        // 009: tick đồng bộ Gmail tự động không chạy trong test; test gọi GmailSyncService trực tiếp.
        r.add("gmail.sync.scheduler-enabled", () -> "false");
        // 009 T095: bí mật không còn trong application.yml; test dùng giá trị giả.
        TestSecrets.register(r);
    }

    @Autowired
    protected JdbcTemplate jdbc;

    private static void loadSchema() {
        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
             Statement st = c.createStatement()) {
            Path root = Path.of("..").toAbsolutePath().normalize();
            // File do pg_dump sinh: tự tạo schema và tự tắt kiểm tra thân hàm khi nạp.
            st.execute(Files.readString(root.resolve("backend/sql/000_full_schema.sql"), StandardCharsets.UTF_8));
            st.execute("SET check_function_bodies = on");
            st.execute("SET search_path TO finance1");
            st.execute(Files.readString(root.resolve("backend/sql/002_ledger_schema.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/003_liability_ledger.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/004_loan_schedule.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/005_recurring_suggestions.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/007_accounts_funds.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/008_dashboard.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/009_gmail_integration.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/010_auth_family.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/011_advance_allocations.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/012_adjustment_undo.sql"), StandardCharsets.UTF_8));
            st.execute(Files.readString(root.resolve("backend/sql/013_liability_zero_start.sql"), StandardCharsets.UTF_8));
            // 009 T097: dữ liệu mẫu ghi id cố định (orders, order_items).
            // Đẩy mọi sequence lên xa để dòng do test tạo không bao giờ trùng id khi loadDumpOnce chạy sau.
            st.execute("""
                    DO $$
                    DECLARE s record;
                    BEGIN
                      FOR s IN SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'finance1' LOOP
                        PERFORM setval(format('%I.%I', 'finance1', s.sequence_name)::regclass, 1000000);
                      END LOOP;
                    END $$""");
        } catch (Exception e) {
            throw new IllegalStateException("Không nạp được schema test", e);
        }
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    /* ================= Fixture ================= */

    protected UUID newFamily() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO families (id, name) VALUES (?, ?)", id, "F-" + id);
        return id;
    }

    protected UUID newUser(UUID familyId) {
        return insertUser(familyId, "MEMBER");
    }

    /** 010: thành viên vai trò Quản trị. */
    protected UUID newAdmin(UUID familyId) {
        return insertUser(familyId, "ADMIN");
    }

    /** 010: tài khoản chưa thuộc gia đình nào (family_id, role = NULL). */
    protected UUID newUserWithoutFamily() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, username, password, email, display_name) VALUES (?, ?, 'x', ?, ?)",
                id, "u-" + id, "u-" + id + "@test.local", "u-" + id);
        return id;
    }

    private UUID insertUser(UUID familyId, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, username, password, email, display_name, family_id, role, family_joined_at)
                VALUES (?, ?, 'x', ?, ?, ?, ?, now())""",
                id, "u-" + id, "u-" + id + "@test.local", "u-" + id, familyId, role);
        return id;
    }

    protected UUID newAccount(UUID familyId, String type, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, family_id, name, type, balance) VALUES (?, ?, ?, ?, 0)",
                id, familyId, name, type);
        return id;
    }

    protected UUID newFund(UUID familyId, UUID accountId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO funds (id, family_id, account_id, name, type, locked) VALUES (?, ?, ?, 'Quỹ', 'GENERAL', false)",
                id, familyId, accountId);
        return id;
    }

    /** Khoản nợ mới với số gốc = remaining, tạo qua sp_create_liability (biến động INITIAL_PRINCIPAL). */
    protected UUID newLiability(UUID familyId, long remaining) {
        UUID id = UUID.randomUUID();
        jdbc.update("CALL sp_create_liability(?, ?, 'Vay ngân hàng', 'BANK', ?, DATE '2026-01-01', NULL, NULL)",
                id, familyId, remaining);
        return id;
    }

    /** Đơn hàng mua trả sau (chưa gắn khoản nợ). */
    protected Integer newOrder(UUID familyId, long totalPayment, LocalDate orderDate) {
        return jdbc.queryForObject(
                "INSERT INTO orders (family_id, order_id, seller, order_date, total_payment) "
                        + "VALUES (?, ?, 'shop', ?, ?) RETURNING id",
                Integer.class, familyId, "OD-" + UUID.randomUUID().toString().substring(0, 8),
                orderDate.atTime(10, 0), totalPayment);
    }

    protected long cachedRemaining(UUID liabilityId) {
        return jdbc.queryForObject("SELECT remaining_amount FROM liabilities WHERE id = ?", Long.class, liabilityId);
    }

    protected String liabilityStatus(UUID liabilityId) {
        return jdbc.queryForObject("SELECT status FROM liabilities WHERE id = ?", String.class, liabilityId);
    }

    /** Mọi khoản nợ của family: cache = giá trị tính từ sổ cái + biến động. */
    protected void assertLiabilitiesReconciled(UUID familyId) {
        Integer bad = jdbc.queryForObject(
                "SELECT count(*) FROM v_liability_reconciliation WHERE family_id = ? AND diff <> 0",
                Integer.class, familyId);
        org.assertj.core.api.Assertions.assertThat(bad).as("khoản nợ lệch sổ cái").isZero();
    }

    protected static final UUID DUMP_FAMILY = UUID.fromString("11111111-1111-1111-1111-111111111111");

    /**
     * Nạp dữ liệu cũ giả lập (test/resources/legacy_sample_data.sql) một lần cho cả container (nhiều lớp test dùng chung DB).
     * Dữ liệu có trước sổ cái nên không qua được trigger: tắt trigger / khóa ngoại trong lúc nạp.
     */
    protected void loadDumpOnce() throws Exception {
        synchronized (AbstractLedgerIT.class) {
            Integer loaded = jdbc.queryForObject("SELECT count(*) FROM families WHERE id = ?", Integer.class, DUMP_FAMILY);
            if (loaded != null && loaded > 0) {
                return;
            }
            String inserts = Files.readString(Path.of("src/test/resources/legacy_sample_data.sql"), StandardCharsets.UTF_8);
            // 009 T097: nạp trong một transaction. Trước đây lỗi giữa chừng để lại dump nạp dở (có families /
            // ledger_entries, thiếu transactions), làm lớp test chạy sau đọc sai và fail theo thứ tự chạy.
            jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) c -> {
                boolean auto = c.getAutoCommit();
                c.setAutoCommit(false);
                try (Statement st = c.createStatement()) {
                    st.execute("SET LOCAL session_replication_role = replica;\n" + inserts);
                    c.commit();
                } catch (java.sql.SQLException e) {
                    c.rollback();
                    throw e;
                } finally {
                    c.setAutoCommit(auto);
                }
                return null;
            });
        }
    }

    /** Chạy một script SQL trong backend/sql (migration). */
    protected void runSqlScript(String name) {
        try {
            Path script = Path.of("..").toAbsolutePath().normalize().resolve("backend/sql/" + name);
            jdbc.execute(Files.readString(script, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Không chạy được " + name, e);
        }
    }

    /**
     * Giả lập dữ liệu cũ (trước sổ cái): ghi thẳng số dư, bỏ qua trigger tg_accounts_balance_guard
     * giống cách nạp dump (session_replication_role = replica). Chỉ dùng trong test.
     */
    protected void forceLegacyBalance(UUID accountId, long balance) {
        jdbc.execute("SET session_replication_role = replica;\n"
                + "UPDATE accounts SET balance = " + balance + " WHERE id = '" + accountId + "';\n"
                + "SET session_replication_role = origin;");
    }

    protected long remaining(UUID liabilityId) {
        return jdbc.queryForObject("SELECT fn_liability_remaining(?)", Long.class, liabilityId);
    }

    /** Body trả nợ trực tiếp từ một tài khoản (giống frontend: type EXPENSE). */
    protected PayLiabilityRequest payRequest(UUID familyId, UUID accountFrom, long amount, String month) {
        PayLiabilityRequest req = new PayLiabilityRequest();
        req.setFamilyId(familyId);
        req.setAccountFrom(accountFrom);
        req.setAmount(amount);
        req.setDate(LocalDate.parse(month + "-05"));
        req.setClosingMonth(month);
        req.setOwnerType("FAMILY");
        req.setType("EXPENSE");
        req.setNote("Trả nợ");
        return req;
    }

    /** Giả lập một tháng đã chốt (chỉ đánh dấu kỳ), khi test không cần bản chốt đầy đủ. */
    protected void markClosed(UUID familyId, String month) {
        jdbc.update("INSERT INTO accounting_periods (family_id, month, status) VALUES (?, ?, 'CLOSED') "
                + "ON CONFLICT (family_id, month) DO UPDATE SET status = 'CLOSED'", familyId, month);
    }

    protected int periodRows(UUID familyId) {
        return jdbc.queryForObject("SELECT count(*) FROM accounting_periods WHERE family_id = ?", Integer.class, familyId);
    }

    /** Đăng nhập giả lập để FamilyContext trả đúng family/user. */
    protected void loginAs(UUID userId, UUID familyId) {
        loginAs(userId, familyId, "MEMBER");
    }

    /** 010: đăng nhập giả lập với vai trò Quản trị. */
    protected void loginAsAdmin(UUID userId, UUID familyId) {
        loginAs(userId, familyId, "ADMIN");
    }

    /** 010: đăng nhập giả lập; familyId = null là tài khoản chưa có gia đình. */
    protected void loginAs(UUID userId, UUID familyId, String role) {
        User u = new User();
        u.setId(userId);
        u.setUsername("u-" + userId);
        u.setPassword("x");
        if (familyId != null) {
            Family f = new Family();
            f.setId(familyId);
            u.setFamily(f);
            u.setRole(role);
        }
        CustomUserDetails d = new CustomUserDetails(u, null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(d, null, d.getAuthorities()));
    }

    /**
     * 008: gán người chi HUSBAND / WIFE cho giao dịch (DB cho phép, nhưng enum OwnerType của Java hiện chỉ có
     * FAMILY / OTHER nên không ghi được qua TransactionService). Chỉ dùng trong test.
     */
    protected void setOwner(UUID transactionId, String owner) {
        jdbc.execute("SET session_replication_role = replica;\n"
                + "UPDATE transactions SET owner_type = '" + owner + "' WHERE id = '" + transactionId + "';\n"
                + "SET session_replication_role = origin;");
    }

    protected long balance(UUID accountId) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", Long.class, accountId);
    }

    protected long ledgerBalance(UUID accountId) {
        return jdbc.queryForObject("SELECT coalesce(sum(amount),0) FROM ledger_lines WHERE account_id = ?", Long.class, accountId);
    }

    protected List<String> entryKinds(UUID txId) {
        return jdbc.queryForList(
                "SELECT kind FROM ledger_entries WHERE transaction_id = ? ORDER BY created_at", String.class, txId);
    }

    /** Mọi tài khoản của family: cache = tổng sổ cái. */
    protected void assertReconciled(UUID familyId) {
        Integer bad = jdbc.queryForObject(
                "SELECT count(*) FROM v_account_reconciliation WHERE family_id = ? AND diff <> 0", Integer.class, familyId);
        org.assertj.core.api.Assertions.assertThat(bad).as("tài khoản lệch sổ cái").isZero();
    }

    /* ================= Khoản vay có lịch (004) ================= */

    @Autowired
    protected com.familyfinance.service.LoanService loanService;

    @Autowired
    protected com.familyfinance.service.MonthDetailService monthDetailService;

    /** Body khoản vay mẫu LD2617555608 (đang trả dở: dư nợ 1.974.810.000 sau kỳ 24/11/2026). */
    protected com.familyfinance.dto.CreateLoanRequest sampleLoan(String contractNo) {
        var r = new com.familyfinance.dto.CreateLoanRequest();
        r.setName("Vay " + contractNo);
        r.setCreditorType("BANK");
        r.setContractNo(contractNo);
        r.setLender("CN DONG DA");
        r.setLoanAmount(2_000_000_000L);
        r.setAnnualRate(new java.math.BigDecimal("4.16"));
        r.setLoanDate(LocalDate.of(2026, 6, 24));
        r.setMaturityDate(LocalDate.of(2059, 7, 24));
        r.setPaymentDay(24);
        r.setCurrentBalance(1_974_810_000L);
        r.setLastPaidDueDate(LocalDate.of(2026, 11, 24));
        return r;
    }

    /** Tạo khoản vay mẫu qua LoanService.createLoan (cần loginAs trước). */
    protected UUID newLoan() {
        return loanService.createLoan(sampleLoan("LD" + UUID.randomUUID().toString().substring(0, 8))).getLiabilityId();
    }

    /** "Trong đó lãi vay" của tháng, đọc từ GET /api/months/{m}/detail. */
    protected long loanInterestOf(UUID familyId, String month) {
        return monthDetailService.getDetail(familyId, month).getSummary().getLoanInterest();
    }

    protected com.familyfinance.dto.LoanPaymentRequest loanPay(UUID accountFrom, int installmentNo, long principal,
                                                               long interest, LocalDate date) {
        var r = new com.familyfinance.dto.LoanPaymentRequest();
        r.setInstallmentNo(installmentNo);
        r.setPrincipal(principal);
        r.setInterest(interest);
        r.setAccountFrom(accountFrom);
        r.setDate(date);
        r.setClosingMonth(java.time.YearMonth.from(date).toString());
        r.setOwnerType("FAMILY");
        return r;
    }

    protected long monthExpense(UUID familyId, String month) {
        return jdbc.queryForObject("SELECT expense FROM fn_month_summary(?, ?)", Long.class, familyId, month);
    }

    /** Mã lỗi nghiệp vụ của một lời gọi (BusinessException hoặc fn_raise trong DB). */
    protected static String errorCode(Runnable call) {
        try {
            call.run();
        } catch (com.familyfinance.common.BusinessException e) {
            return e.getCode();
        } catch (RuntimeException e) {
            return com.familyfinance.common.StoredProcedureErrors.code(e).orElse(e.getClass().getSimpleName());
        }
        return null;
    }

    /* ================= Mục cố định (005) ================= */

    /** Mục cố định tạo thẳng bằng JDBC (không qua màn hình cấu hình). type: INCOME/EXPENSE/TRANSFER. */
    protected UUID recurringItem(UUID familyId, String name, String type, UUID accountFrom, UUID accountTo,
                                 long fixedAmount, int suggestionDay, String firstSuggestionMonth) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO recurring_items (id, family_id, name, type, owner_type, account_from, account_to, "
                        + "pattern_type, fixed_amount, start_month, active, suggestion_day, first_suggestion_month) "
                        + "VALUES (?, ?, ?, ?, 'FAMILY', ?, ?, 'FIXED', ?, ?, true, ?, ?)",
                id, familyId, name, type, accountFrom, accountTo, fixedAmount, firstSuggestionMonth, suggestionDay,
                firstSuggestionMonth);
        return id;
    }

    protected static final LocalDate D = LocalDate.of(2026, 12, 5);
    protected static final String M = "2026-12";
}
