package com.familyfinance.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spec 003 US5 / T038 (research R10): biến quy ước "một cửa ghi" thành kiểm tra tự động.
 * JUnit thuần — không cần Spring, DB hay Docker.
 *
 * <ul>
 *   <li>Chỉ TransactionService gọi thủ tục ghi: saveTransaction, deleteTransaction,
 *       liabilityMovementRepo.record.</li>
 *   <li>Không ai lưu khoản nợ qua JPA (liabilityRepo.save / saveAll): cache do DB ghi.</li>
 *   <li>Chỉ AccountService được lưu tài khoản (tạo mới với số dư 0).</li>
 * </ul>
 */
class SingleWritePathTest {

    private static final Path SRC = Path.of("src/main/java/com/familyfinance");

    private record Rule(Pattern pattern, String allowedFile, String why) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule(Pattern.compile("\\.saveTransaction\\("), "service/TransactionService.java",
                    "ghi giao dịch phải đi qua TransactionService"),
            new Rule(Pattern.compile("\\.deleteTransaction\\("), "service/TransactionService.java",
                    "hủy giao dịch phải đi qua TransactionService"),
            new Rule(Pattern.compile("[Rr]epo\\.undoAdjustment\\("), "service/TransactionService.java",
                    "hoàn tác điều chỉnh (012) phải đi qua TransactionService"),
            // (?<![Ff]und): fundMovementRepo (007, phân bổ quỹ) có rule riêng bên dưới.
            new Rule(Pattern.compile("(?<![Ff]und)[Mm]ovementRepo\\.record\\("), "service/TransactionService.java",
                    "biến động nợ phải đi qua TransactionService"),
            new Rule(Pattern.compile("loanPaymentRepo\\.record\\("), "service/TransactionService.java",
                    "liên kết khoản trả nợ vay (004) phải đi qua TransactionService"),
            new Rule(Pattern.compile("liabilityRepo\\.create\\("), "service/TransactionService.java",
                    "tạo khoản nợ (biến động gốc ban đầu) phải đi qua TransactionService"),
            new Rule(Pattern.compile("liabilityRepo\\.save(All)?\\("), null,
                    "khoản nợ không được lưu qua JPA; số nợ là giá trị tính ra"),
            new Rule(Pattern.compile("accountRepo\\.save(All)?\\("), "service/AccountService.java",
                    "chỉ AccountService được tạo tài khoản; số dư do sổ cái ghi"),
            new Rule(Pattern.compile("[Ff]undMovementRepo\\.(record|reverseBatch)\\("), "service/FundService.java",
                    "phân bổ quỹ (007) chỉ ghi qua FundService"),
            new Rule(Pattern.compile("accountRepo\\.createAccount\\("), "service/AccountService.java",
                    "tạo tài khoản + số dư ban đầu (007) chỉ qua AccountService"),
            new Rule(Pattern.compile("decisionRepo\\.(save|saveAndFlush|saveAll|delete)\\w*\\("),
                    "service/RecurringSuggestionService.java",
                    "quyết định gợi ý cố định (005) chỉ ghi cùng giao dịch trong RecurringSuggestionService"),
            // 009 T089: liên kết Gmail chỉ bị xóa khi người dùng hủy (FR-021, SC-003); scheduler cũ từng xóa khi lỗi.
            new Rule(Pattern.compile("gmailAccountRepo\\.delete(ById|All)?\\("), "service/gmail/GmailLinkService.java",
                    "liên kết Gmail chỉ bị xóa khi người dùng hủy (009 FR-021, SC-003)"),
            new Rule(Pattern.compile("advanceAllocationRepo\\.record\\("), "service/TransactionService.java",
                    "phân bổ hoàn trả tạm ứng (011) phải đi qua TransactionService"));

    @Test
    void moneyAndDebtAreWrittenOnlyThroughTransactionService() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SRC)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String rel = SRC.relativize(file).toString().replace('\\', '/');
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (line.startsWith("//") || line.startsWith("*") || line.startsWith("/*")) {
                        continue;
                    }
                    for (Rule rule : RULES) {
                        if (rule.pattern().matcher(line).find() && !rel.equals(rule.allowedFile())) {
                            violations.add(rel + ":" + (i + 1) + " — " + rule.why() + ": " + line);
                        }
                    }
                }
            }
        }
        assertThat(violations).as("Đường ghi ngoài cửa ghi chung").isEmpty();
    }

    /**
     * 008 T084: dashboard chỉ đọc số liệu tiền. Package analytics không gọi bất kỳ thao tác ghi nào; package dashboard
     * chỉ ghi bảng cấu hình của chính nó (configRepo / revisionRepo), không chạm repository tiền.
     */
    @Test
    void analyticsAndDashboardNeverWriteMoney() throws IOException {
        List<String> violations = new ArrayList<>();
        violations.addAll(writesOutside("service/analytics", Set.of()));
        violations.addAll(writesOutside("service/dashboard", Set.of("config", "revision")));
        assertThat(violations).as("Dashboard không được ghi dữ liệu tiền (Nguyên tắc III)").isEmpty();
    }

    /**
     * 010 T117: đăng nhập / gia đình / thư chỉ ghi bảng của chính chúng (users, families, phiên, lời mời, nhật ký,
     * token đặt lại, bộ đếm), không chạm repository tiền hay đường ghi giao dịch (Nguyên tắc III).
     */
    @Test
    void authFamilyMailNeverWriteMoney() throws IOException {
        Set<String> own = Set.of("user", "family", "userSession", "session", "familyInvitation", "invitation",
                "familyActivity", "passwordResetToken", "token", "resetToken", "authThrottle", "throttle");
        List<String> violations = new ArrayList<>();
        for (String pkg : List.of("service/auth", "service/family", "service/mail")) {
            violations.addAll(writesOutside(pkg, own));
        }
        assertThat(violations).as("Đăng nhập / gia đình không được ghi dữ liệu tiền (Nguyên tắc III)").isEmpty();
    }

    /** Lệnh ghi qua repository ngoài các repo cho phép (tên biến trước "Repo"), hoặc gọi đường ghi tiền. */
    private static List<String> writesOutside(String pkg, Set<String> allowedRepos) throws IOException {
        Pattern write = Pattern.compile("(\\w+)[Rr]epo\\.(save|saveAll|saveAndFlush|delete|deleteAll|insert|update|append"
                + "|record|create|prune|reverse|mark|join|leave|change|revoke|touch|supersede|upsert|dissolve|expire)\\w*\\(");
        Pattern sql = Pattern.compile("sp_save_transaction|fn_post_entry|saveTransaction\\(|executeAsSystem\\(");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SRC.resolve(pkg))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    var m = write.matcher(line);
                    boolean bad = false;
                    while (m.find()) {
                        if (!allowedRepos.contains(m.group(1))) {
                            bad = true;
                        }
                    }
                    if (bad || sql.matcher(line).find()) {
                        violations.add(file.getFileName() + ":" + (i + 1) + " — " + line);
                    }
                }
            }
        }
        return violations;
    }
}
