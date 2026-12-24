package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.AutoConfigRequest;
import com.familyfinance.dto.AutoConfigResponse;
import com.familyfinance.service.AutoConfigService;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 009 T079: quy tắc tự gắn đơn từ email vào khoản nợ (US4, FR-029–FR-031). */
class AutoConfigIT extends AbstractLedgerIT {

    private static final String M = "2026-11";

    @Autowired
    AutoConfigService service;

    @Autowired
    LiabilityService liabilityService;

    @Autowired
    TransactionService tx;

    @Autowired
    com.familyfinance.service.LoanService loanService;

    private static String code(Runnable r) {
        try {
            r.run();
        } catch (BusinessException e) {
            return e.getCode();
        }
        return null;
    }

    private static AutoConfigRequest req(UUID liabilityId, boolean enabled) {
        AutoConfigRequest r = new AutoConfigRequest();
        r.setType("SHOPEE");
        r.setLiabilityId(liabilityId);
        r.setEnabled(enabled);
        return r;
    }

    @Test
    void enableRequiresActiveLiability_andResolveSkipsPaidOff() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID cash = newAccount(fam, "CASH", "Chung");
        tx.save(TxFactory.income(cash, 5_000_000, M));
        UUID active = newLiability(fam, 1_000_000);
        UUID paid = newLiability(fam, 500_000);
        liabilityService.pay(paid, payRequest(fam, cash, 500_000, M));
        assertThat(liabilityStatus(paid)).isEqualTo("PAID_OFF");

        // (a) khoản nợ đang hoạt động
        AutoConfigResponse ok = service.upsert(req(active, true));
        assertThat(ok.getEnabled()).isTrue();
        assertThat(ok.getLiabilityName()).isEqualTo("Vay ngân hàng");
        assertThat(ok.getLiabilityStatus()).isEqualTo("ACTIVE");
        assertThat(service.resolveLiabilityIdForOrder(fam, "SHOPEE")).isEqualTo(active);

        // (b) khoản nợ đã trả xong: bật bị từ chối, lưu ở trạng thái tắt thì được
        assertThat(code(() -> service.upsert(req(paid, true)))).isEqualTo("AUTO_CONFIG_LIABILITY_INACTIVE");
        AutoConfigResponse off = service.upsert(req(paid, false));
        assertThat(off.getEnabled()).isFalse();
        assertThat(off.getLiabilityStatus()).isEqualTo("PAID_OFF");

        // (c) bật lại qua toggle cũng bị từ chối
        assertThat(code(() -> service.toggle(off.getId(), true))).isEqualTo("AUTO_CONFIG_LIABILITY_INACTIVE");

        // (d) cấu hình đang bật nhưng khoản nợ đã trả xong → không tự gắn
        jdbc.update("UPDATE auto_configs SET enabled = true WHERE id = ?", off.getId());
        assertThat(service.resolveLiabilityIdForOrder(fam, "SHOPEE")).isNull();
    }

    @Test
    void listDefaultsToLoggedInFamily() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID debt = newLiability(fam, 100_000);
        service.upsert(req(debt, true));

        // (e)
        assertThat(service.listByFamilyId(null)).singleElement()
                .satisfies(c -> assertThat(c.getLiabilityId()).isEqualTo(debt));
        assertThat(code(() -> service.listByFamilyId(newFamily()))).isEqualTo("TX_FAMILY_MISMATCH");
    }

    /** 013: khoản trả sau tạo 0 đồng (chưa có đơn) vẫn ACTIVE, làm đích tự gắn đơn được; gắn / gỡ đơn đổi số nợ. */
    @Test
    void zeroStartLiability_isActive_acceptsOrders() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        var create = new com.familyfinance.dto.LiabilityCreateRequest();
        create.setName("Shopee trả sau");
        create.setCreditorType("PERSON");
        create.setAmount(0L);
        create.setStartDate(java.time.LocalDate.of(2026, 11, 1));
        UUID shopee = liabilityService.create(create).getId();

        assertThat(liabilityStatus(shopee)).isEqualTo("ACTIVE");
        assertThat(remaining(shopee)).isZero();
        var item = loanService.overview(java.time.LocalDate.of(2026, 11, 20)).getItems().stream()
                .filter(i -> i.getLiabilityId().equals(shopee)).findFirst().orElseThrow();
        assertThat(item.getStatus()).isEqualTo("ACTIVE");
        assertThat(item.getDisplayStatus()).isEqualTo("ACTIVE");

        assertThat(service.upsert(req(shopee, true)).getEnabled()).isTrue();
        assertThat(service.resolveLiabilityIdForOrder(fam, "SHOPEE")).isEqualTo(shopee);

        Integer order = newOrder(fam, 350_000, java.time.LocalDate.of(2026, 11, 10));
        liabilityService.attachMultiple(shopee, java.util.List.of(order));
        assertThat(remaining(shopee)).isEqualTo(350_000);
        assertThat(liabilityStatus(shopee)).isEqualTo("ACTIVE");

        // Gỡ hết đơn: số gốc về 0 = chưa phát sinh nợ, vẫn ACTIVE (không phải "đã tất toán").
        liabilityService.detachMultiple(java.util.List.of(order));
        assertThat(remaining(shopee)).isZero();
        assertThat(liabilityStatus(shopee)).isEqualTo("ACTIVE");
        assertLiabilitiesReconciled(fam);
    }

    @Test
    void negativeLiabilityAmount_isRejectedByDatabase() {
        UUID fam = newFamily();
        assertThat(errorCode(() -> newLiability(fam, -1))).isEqualTo("AMOUNT_INVALID");
    }
}
