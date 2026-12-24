package com.familyfinance;

import com.familyfinance.ledger.AbstractLedgerIT;
import org.junit.jupiter.api.Test;

/**
 * Khởi động toàn bộ context. 009 T095: dùng PostgreSQL của Testcontainers và bí mật giả (TestSecrets) như các test
 * tích hợp khác, thay vì kết nối DB thật bằng mật khẩu trong application.yml (đã gỡ khỏi mã nguồn).
 */
class FamilyFinanceApplicationTests extends AbstractLedgerIT {

    @Test
    void contextLoads() {
    }

}
