package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import com.familyfinance.domain.enumtype.GmailSyncRunStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.dto.gmail.GmailMessageDTO;
import com.familyfinance.dto.gmail.RetryResultDTO;
import com.familyfinance.dto.gmail.SyncRunDTO;
import com.familyfinance.dto.gmail.SyncRunDetailDTO;
import com.familyfinance.service.GeminiException;
import com.familyfinance.service.gmail.GmailLogService;
import com.familyfinance.service.gmail.GmailMessageService;
import com.familyfinance.service.gmail.GmailSyncService;
import com.familyfinance.service.google.GoogleApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 009 T059: "Đồng bộ ngay", nhật ký, "Thử lại", "Bỏ qua" (US2, FR-018–FR-024). */
class GmailManualSyncIT extends GmailTestSupport {

    @Autowired
    GmailSyncService sync;

    @Autowired
    GmailLogService logs;

    @Autowired
    GmailMessageService messages;

    private static String code(Runnable r) {
        try {
            r.run();
        } catch (BusinessException e) {
            return e.getCode();
        }
        return null;
    }

    /** Chờ lượt chạy nền kết thúc (tối đa 30 giây). */
    private SyncRunDetailDTO await(UUID runId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        SyncRunDetailDTO run = logs.getRun(runId);
        while (run.getStatus() == GmailSyncRunStatus.RUNNING && System.nanoTime() < deadline) {
            Thread.sleep(100);
            run = logs.getRun(runId);
        }
        return run;
    }

    @Test
    void manualSync_summaryCountsKnownAndNew_andJoinsRunningRun() throws Exception {
        UUID fam = newFamily();
        UUID user = newUser(fam);
        loginAs(user, fam);
        String box = mailbox();
        Long link = newLink(fam, box);
        String p = "m1-" + UUID.randomUUID().toString().substring(0, 6);
        // 5 email đã nhập trước đó
        for (int i = 0; i < 5; i++) {
            Integer order = jdbc.queryForObject("INSERT INTO orders (family_id, order_id, total_payment, email_id) VALUES (?, ?, 1000, ?) RETURNING id",
                    Integer.class, fam, p + "-old" + i, p + "old" + i);
            jdbc.update("INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status, order_id) VALUES (?, ?, ?, ?, 'ORDER_CREATED', ?)",
                    fam, box, p + "old" + i, link, order);
        }
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(p + "old" + i);
        }
        ids.addAll(List.of(p + "a", p + "b", p + "c"));
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean())).thenReturn(ids);
        when(google.getMessage(anyString(), anyString())).thenAnswer(inv -> mail(inv.getArgument(1)));

        CountDownLatch release = new CountDownLatch(1);
        when(gemini.extract(anyString())).thenAnswer(inv -> {
            release.await(20, TimeUnit.SECONDS);
            return extracted(p + "-" + UUID.randomUUID().toString().substring(0, 5), 30_000);
        });

        SyncRunDTO first = sync.startManual(link);
        assertThat(first.isJoined()).isFalse();
        assertThat(first.getTrigger()).isEqualTo(GmailSyncTrigger.MANUAL);
        assertThat(first.getTriggeredBy().getUserId()).isEqualTo(user);

        // (a) bấm lần hai khi lượt đầu còn chạy → cùng lượt
        SyncRunDTO second = sync.startManual(link);
        assertThat(second.isJoined()).isTrue();
        assertThat(second.getId()).isEqualTo(first.getId());

        release.countDown();
        SyncRunDetailDTO done = await(first.getId());
        // (b) "Tìm thấy 8 · Đơn mới 3 · Bỏ qua 5 · Lỗi 0"
        assertThat(done.getStatus()).isEqualTo(GmailSyncRunStatus.SUCCESS);
        assertThat(done.getFoundCount()).isEqualTo(8);
        assertThat(done.getCreatedCount()).isEqualTo(3);
        assertThat(done.getSkippedCount()).isEqualTo(5);
        assertThat(done.getFailedCount()).isZero();
        assertThat(done.getPreviouslyKnownCount()).isEqualTo(5);
        // (h) chi tiết email: tiêu đề, ngày nhận, mã đơn
        assertThat(done.getItems()).hasSize(3).allSatisfy(item -> {
            assertThat(item.getOutcome()).isEqualTo(GmailRunItemOutcome.ORDER_CREATED);
            assertThat(item.getSubject()).contains("đã giao hàng thành công");
            assertThat(item.getReceivedAt()).isNotNull();
            assertThat(item.getOrderCode()).startsWith(p + "-");
        });
        assertThat(count("SELECT count(*) FROM gmail_sync_runs WHERE link_id = ?", link)).isEqualTo(1);
    }

    @Test
    void needsReconnect_blocksManualSync() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        Long link = newLink(fam, mailbox());
        jdbc.update("UPDATE gmail_account SET status = 'NEEDS_RECONNECT' WHERE id = ?", link);
        assertThat(code(() -> sync.startManual(link))).isEqualTo("GMAIL_LINK_NEEDS_RECONNECT");
        assertThat(sync.startManualAll().getSkipped()).singleElement()
                .satisfies(s -> assertThat(s.getLinkId()).isEqualTo(link));
    }

    @Test
    void retryAndIgnoreFailedEmails() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        String box = mailbox();
        Long link = newLink(fam, box);
        String p = "m3-" + UUID.randomUUID().toString().substring(0, 6);
        Long okMsg = jdbc.queryForObject("""
                INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status, attempts, reason_code)
                VALUES (?, ?, ?, ?, 'FAILED', 3, 'EXTRACT_FAILED') RETURNING id
                """, Long.class, fam, box, p + "ok", link);
        Long badMsg = jdbc.queryForObject("""
                INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status, attempts, reason_code)
                VALUES (?, ?, ?, ?, 'FAILED', 1, 'EXTRACT_FAILED') RETURNING id
                """, Long.class, fam, box, p + "bad", link);
        when(google.getMessage(anyString(), anyString())).thenAnswer(inv -> mail(inv.getArgument(1)));

        // Danh sách "Email lỗi": "Cần bạn xử lý" trước
        List<GmailMessageDTO> failed = messages.listFailed(null);
        assertThat(failed).extracting(GmailMessageDTO::getId).containsExactly(okMsg, badMsg);
        assertThat(failed.get(0).isNeedsUser()).isTrue();
        assertThat(failed.get(1).isAutoRetryPending()).isTrue();
        assertThat(failed.get(1).getReason().getMessage()).isEqualTo(GmailReasonCode.EXTRACT_FAILED.message);

        // (d) thử lại thành công → ORDER_CREATED, lượt RETRY, attempts giữ nguyên
        when(gemini.extract(anyString())).thenReturn(extracted(p + "-OK", 40_000));
        RetryResultDTO ok = messages.retry(okMsg);
        assertThat(ok.getOutcome()).isEqualTo(GmailRunItemOutcome.ORDER_CREATED);
        assertThat(ok.getOrderCode()).isEqualTo(p + "-OK");
        assertThat(jdbc.queryForObject("SELECT trigger FROM gmail_sync_runs WHERE id = ?", String.class, ok.getRunId())).isEqualTo("RETRY");
        assertThat(count("SELECT attempts FROM gmail_messages WHERE id = ?", okMsg)).isEqualTo(3);

        // (e) thử lại vẫn lỗi → outcome FAILED, không ném, attempts không tăng
        when(gemini.extract(anyString())).thenThrow(new GeminiException(GmailReasonCode.EXTRACT_FAILED, "x", null));
        RetryResultDTO bad = messages.retry(badMsg);
        assertThat(bad.getOutcome()).isEqualTo(GmailRunItemOutcome.FAILED);
        assertThat(bad.getMessage().getReason().getCode()).isEqualTo("EXTRACT_FAILED");
        assertThat(count("SELECT attempts FROM gmail_messages WHERE id = ?", badMsg)).isEqualTo(1);

        // thử lại khi hộp thư đang có lượt khác
        jdbc.update("UPDATE gmail_account SET current_run_id = ?, lease_until = now() + interval '5 minutes' WHERE id = ?",
                UUID.randomUUID(), link);
        assertThat(code(() -> messages.retry(badMsg))).isEqualTo("GMAIL_SYNC_RUNNING");
        jdbc.update("UPDATE gmail_account SET current_run_id = NULL, lease_until = NULL WHERE id = ?", link);

        // (f) bỏ qua → IGNORED, không xử lý lại; bỏ qua lần hai → lỗi
        messages.ignore(badMsg);
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_messages WHERE id = ?", String.class, badMsg)).isEqualTo("IGNORED");
        assertThat(code(() -> messages.ignore(badMsg))).isEqualTo("GMAIL_MESSAGE_NOT_FAILED");
        assertThat(code(() -> messages.retry(okMsg))).isEqualTo("GMAIL_MESSAGE_NOT_FAILED");
        assertThat(messages.listFailed(null)).isEmpty();
    }

    /** T099: "Thử lại" gặp quyền Google bị thu hồi → thẻ "Cần kết nối lại", lượt RETRY đóng ở FAILED. */
    @Test
    void retryWithRevokedAccess_marksLinkNeedsReconnect_andClosesRun() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        String box = mailbox();
        Long link = newLink(fam, box);
        Long msg = jdbc.queryForObject("""
                INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status, attempts, reason_code)
                VALUES (?, ?, ?, ?, 'FAILED', 1, 'EXTRACT_FAILED') RETURNING id
                """, Long.class, fam, box, "rv-" + UUID.randomUUID(), link);
        // Token hết hạn → phải làm mới → Google trả invalid_grant.
        jdbc.update("UPDATE gmail_account SET expiry = timestamp '2000-01-01' WHERE id = ?", link);
        when(google.refresh(anyString())).thenThrow(new GoogleApiException(
                GoogleApiException.Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED, "invalid_grant"));

        assertThat(code(() -> messages.retry(msg))).isEqualTo("GMAIL_LINK_NEEDS_RECONNECT");
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_account WHERE id = ?", String.class, link))
                .isEqualTo("NEEDS_RECONNECT");
        assertThat(jdbc.queryForObject("SELECT last_error_code FROM gmail_account WHERE id = ?", String.class, link))
                .isEqualTo("GOOGLE_ACCESS_REVOKED");
        assertThat(jdbc.queryForObject("SELECT status FROM gmail_sync_runs WHERE link_id = ? AND trigger = 'RETRY'", String.class, link))
                .isEqualTo("FAILED");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ? AND current_run_id IS NULL", link)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ?", link)).isEqualTo(1); // không bị xóa
    }

    @Test
    void logHidesEmptyRunsByDefault() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        Long link = newLink(fam, mailbox());
        jdbc.update("INSERT INTO gmail_sync_runs (id, family_id, link_id, trigger, status, started_at, has_changes) VALUES (?, ?, ?, 'AUTO', 'SUCCESS', now() - interval '2 minutes', false)",
                UUID.randomUUID(), fam, link);
        UUID changed = UUID.randomUUID();
        jdbc.update("INSERT INTO gmail_sync_runs (id, family_id, link_id, trigger, status, started_at, created_count, has_changes) VALUES (?, ?, ?, 'AUTO', 'SUCCESS', now(), 2, true)",
                changed, fam, link);

        assertThat(logs.listRuns(null, true, 0, 20).getItems()).extracting(SyncRunDTO::getId).containsExactly(changed);
        assertThat(logs.listRuns(link, false, 0, 20).getItems()).hasSize(2);
        assertThat(logs.listRuns(null, false, 0, 1).isHasMore()).isTrue();
    }
}
