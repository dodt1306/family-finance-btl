package com.familyfinance.ledger;

import com.familyfinance.dto.gmail.ActionRequiredDTO;
import com.familyfinance.dto.gmail.GmailLinkDTO;
import com.familyfinance.dto.gmail.GmailLinkUpdateRequest;
import com.familyfinance.dto.gmail.GmailSyncSettingsDTO;
import com.familyfinance.dto.gmail.GmailSyncSettingsRequest;
import com.familyfinance.domain.enumtype.GmailDisplayStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.service.gmail.GmailLinkService;
import com.familyfinance.service.gmail.GmailSettingsService;
import com.familyfinance.service.gmail.GmailSyncService;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 009 T071: thiết lập đồng bộ, tạm dừng, đếm cảnh báo (US3, FR-003, FR-026–FR-028). */
class GmailSettingsIT extends GmailTestSupport {

    @Autowired
    GmailSettingsService settings;

    @Autowired
    GmailLinkService links;

    @Autowired
    GmailSyncService sync;

    @Autowired
    GmailAccountRepo accountRepo;

    @Autowired
    Validator validator;

    private static GmailSyncSettingsRequest req(boolean auto, int interval, int lookback) {
        GmailSyncSettingsRequest r = new GmailSyncSettingsRequest();
        r.setAutoSyncEnabled(auto);
        r.setIntervalMinutes(interval);
        r.setInitialLookbackDays(lookback);
        return r;
    }

    @Test
    void defaults_thenIntervalChangeReschedules() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        Long link = newLink(fam, mailbox());

        // (a) mặc định, không tạo dòng
        GmailSyncSettingsDTO d = settings.get();
        assertThat(d.isAutoSyncEnabled()).isTrue();
        assertThat(d.getIntervalMinutes()).isEqualTo(15);
        assertThat(d.getInitialLookbackDays()).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM gmail_sync_settings WHERE family_id = ?", fam)).isZero();

        // (b) đổi chu kỳ → lượt kế tiếp = lần gần nhất + 60 phút
        Instant last = Instant.now().minus(Duration.ofMinutes(10));
        jdbc.update("UPDATE gmail_account SET last_sync_finished_at = ? WHERE id = ?", Timestamp.from(last), link);
        settings.update(req(true, 60, 30));
        Instant next = jdbc.queryForObject("SELECT next_sync_at FROM gmail_account WHERE id = ?", Timestamp.class, link).toInstant();
        // DB lưu micro giây: so trong sai số 1 giây.
        assertThat(Duration.between(last, next).minusMinutes(60).abs()).isLessThan(Duration.ofSeconds(1));
        assertThat(accountRepo.findDueIds()).doesNotContain(link);

        // (c) chu kỳ không hợp lệ
        assertThat(validator.validate(req(true, 45, 30))).isNotEmpty();
        assertThat(validator.validate(req(true, 30, 14))).isNotEmpty();
        assertThat(validator.validate(req(true, 360, 90))).isEmpty();
    }

    @Test
    void autoSyncOff_andPausedLinks_areNotDue_butManualStillWorks() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        Long a = newLink(fam, mailbox());
        Long b = newLink(fam, mailbox());
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean())).thenReturn(List.of());

        // (d) tắt tự động cho cả gia đình
        settings.update(req(false, 15, 30));
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE family_id = ?", fam);
        assertThat(accountRepo.findDueIds()).doesNotContain(a, b);
        assertThat(links.list()).allSatisfy(l -> assertThat(l.getNextSyncAt()).isNull());

        // (e) bật lại; tạm dừng b
        settings.update(req(true, 15, 30));
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE family_id = ?", fam);
        GmailLinkUpdateRequest pause = new GmailLinkUpdateRequest();
        pause.setPaused(true);
        GmailLinkDTO paused = links.update(b, pause);
        assertThat(paused.getDisplayStatus()).isEqualTo(GmailDisplayStatus.PAUSED);
        assertThat(paused.getNextSyncAt()).isNull();
        assertThat(accountRepo.findDueIds()).contains(a).doesNotContain(b);
        assertThat(sync.startManual(b).isJoined()).isFalse(); // vẫn "Đồng bộ ngay" được

        // Tiếp tục khi đã quá hạn → đến hạn ngay
        jdbc.update("UPDATE gmail_account SET current_run_id = NULL, lease_until = NULL, next_sync_at = now() - interval '1 hour' WHERE id = ?", b);
        pause.setPaused(false);
        links.update(b, pause);
        assertThat(accountRepo.findDueIds()).contains(b);
    }

    @Test
    void actionRequiredCountsOnlyWhatNeedsTheUser() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        Long broken = newLink(fam, mailbox());
        Long flaky = newLink(fam, mailbox());
        jdbc.update("UPDATE gmail_account SET status = 'NEEDS_RECONNECT' WHERE id = ?", broken);
        jdbc.update("UPDATE gmail_account SET status = 'TEMP_ERROR', consecutive_failures = 5 WHERE id = ?", flaky);
        for (int i = 0; i < 2; i++) {
            jdbc.update("INSERT INTO gmail_messages (family_id, mailbox_email, message_id, status, attempts) VALUES (?, 'x@gmail.com', ?, 'FAILED', 3)",
                    fam, "ex" + i + UUID.randomUUID());
        }
        jdbc.update("INSERT INTO gmail_messages (family_id, mailbox_email, message_id, status, attempts) VALUES (?, 'x@gmail.com', ?, 'FAILED', 1)",
                fam, "fresh" + UUID.randomUUID());

        // (f)
        ActionRequiredDTO ar = links.overview().getActionRequired();
        assertThat(ar.getNeedsReconnect()).isEqualTo(1);
        assertThat(ar.getPersistentErrors()).isEqualTo(1);
        assertThat(ar.getExhaustedEmails()).isEqualTo(2);
        assertThat(ar.getTotal()).isEqualTo(4);
        assertThat(links.overview().getFailedEmails()).isEqualTo(3);
        assertThat(links.list()).filteredOn(GmailLinkDTO::isAttention).hasSize(2);
    }

    @Test
    void initialSyncRunsEvenWhenAutoSyncIsOff_andScriptIsRerunnable() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        settings.update(req(false, 15, 30));
        Long link = newLink(fam, mailbox());
        jdbc.update("UPDATE gmail_account SET status = 'INITIAL_SYNC', next_sync_at = now() + interval '1 hour' WHERE id = ?", link);
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean())).thenReturn(List.of());

        // FR-012: lượt đầu sau khi liên kết vẫn chạy dù tự động đồng bộ đang tắt / chưa tới hạn.
        assertThat(sync.runSync(link, GmailSyncTrigger.INITIAL, null)).isPresent();
        // Đã đồng bộ thành công: INITIAL gửi lại bị xét như AUTO (tắt tự động) → không chạy.
        assertThat(sync.runSync(link, GmailSyncTrigger.INITIAL, null)).isEmpty();

        // T007 / T093: script 009 chạy lại được, không lỗi, không mất dữ liệu.
        runSqlScript("009_gmail_integration.sql");
        runSqlScript("009_gmail_integration.sql");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ?", link)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM pg_indexes WHERE indexname IN ('uq_orders_family_email', 'uq_gmail_account_email')"))
                .isEqualTo(2);
    }

    @Test
    void lookbackSettingDrivesInitialQuery() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        settings.update(req(true, 15, 90));
        Long link = newLink(fam, mailbox());
        jdbc.update("UPDATE gmail_account SET status = 'INITIAL_SYNC', next_sync_at = now() - interval '1 minute' WHERE id = ?", link);
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean())).thenReturn(List.of());

        // (g)
        sync.runSync(link, GmailSyncTrigger.INITIAL, null);
        verify(google).listMessageIds(anyString(), contains("newer_than:90d"), anyInt(), anyBoolean());
    }
}
