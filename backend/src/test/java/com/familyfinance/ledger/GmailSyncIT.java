package com.familyfinance.ledger;

import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.domain.enumtype.GmailSyncRunStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailMessageRepo;
import com.familyfinance.service.GeminiException;
import com.familyfinance.service.gmail.GmailSyncService;
import com.familyfinance.service.google.GoogleApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 009 T037: bộ máy đồng bộ Gmail trên PostgreSQL thật — chống trùng (FR-020, SC-005), lease (FR-019),
 * giới hạn 3 lần (FR-024, SC-009), không xóa liên kết khi lỗi (FR-021, SC-003).
 */
class GmailSyncIT extends GmailTestSupport {

    @Autowired
    GmailSyncService sync;

    @Autowired
    GmailAccountRepo accountRepo;

    @Autowired
    GmailMessageRepo messageRepo;

    private GmailSyncRun run(Long linkId, GmailSyncTrigger trigger) {
        // Lượt AUTO / INITIAL chỉ chạy khi đến hạn: đặt lại next_sync_at cho từng lần gọi trong test.
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE id = ?", linkId);
        return sync.runSync(linkId, trigger, null).orElseThrow();
    }

    private String linkStatus(Long id) {
        return jdbc.queryForObject("SELECT status FROM gmail_account WHERE id = ?", String.class, id);
    }

    private void stubMails(String... ids) {
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean())).thenReturn(List.of(ids));
        for (String id : ids) {
            when(google.getMessage(anyString(), eq(id))).thenReturn(mail(id));
        }
    }

    @Test
    void createsOrders_thenSkipsKnownEmails() {
        UUID fam = newFamily();
        String box = mailbox();
        Long link = newLink(fam, box);
        String p = "s1-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(p + "a", p + "b", p + "c");
        when(gemini.extract(anyString())).thenReturn(
                extracted(p + "-A", 100_000), extracted(p + "-B", 200_000), extracted(p + "-C", 300_000));

        GmailSyncRun first = run(link, GmailSyncTrigger.INITIAL);
        assertThat(first.getStatus()).isEqualTo(GmailSyncRunStatus.SUCCESS);
        assertThat(first.getFoundCount()).isEqualTo(3);
        assertThat(first.getCreatedCount()).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM orders WHERE family_id = ?", fam)).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM gmail_messages WHERE family_id = ? AND status = 'ORDER_CREATED'", fam)).isEqualTo(3);
        assertThat(linkStatus(link)).isEqualTo("ACTIVE");

        // (b) Chạy lại cùng mã: không đơn mới, 3 email "đã biết".
        GmailSyncRun second = run(link, GmailSyncTrigger.MANUAL);
        assertThat(second.getCreatedCount()).isZero();
        assertThat(second.getSkippedCount()).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM orders WHERE family_id = ?", fam)).isEqualTo(3);
        verify(gemini, times(3)).extract(anyString());

        // Số đơn theo hộp thư (data-model §6)
        assertThat(messageRepo.countOrdersImported(fam)).singleElement()
                .satisfies(r -> assertThat(r.getTotal()).isEqualTo(3));
    }

    @Test
    void concurrentRunsOnSameMailbox_onlyOneRuns_noDuplicateOrders() throws Exception {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        String p = "s2-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(p + "a", p + "b");
        when(gemini.extract(anyString())).thenAnswer(inv -> {
            Thread.sleep(300);
            return extracted(p + "-" + UUID.randomUUID().toString().substring(0, 4), 50_000);
        });
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE id = ?", link);

        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Optional<GmailSyncRun>> a = pool.submit(() -> { start.await(); return sync.runSync(link, GmailSyncTrigger.MANUAL, null); });
            Future<Optional<GmailSyncRun>> b = pool.submit(() -> { start.await(); return sync.runSync(link, GmailSyncTrigger.MANUAL, null); });
            int ran = (a.get(30, TimeUnit.SECONDS).isPresent() ? 1 : 0) + (b.get(30, TimeUnit.SECONDS).isPresent() ? 1 : 0);
            assertThat(ran).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("SELECT count(*) FROM gmail_sync_runs WHERE link_id = ?", link)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM orders WHERE family_id = ?", fam)).isEqualTo(2);
        assertThat(count("""
                SELECT count(*) FROM (SELECT email_id FROM orders WHERE family_id = ? GROUP BY email_id HAVING count(*) > 1) d
                """, fam)).isZero();
    }

    @Test
    void aiRateLimit_defersWithoutCountingAttempt() {
        UUID fam = newFamily();
        String box = mailbox();
        Long link = newLink(fam, box);
        String p = "s3-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(p + "a", p + "b");
        when(gemini.extract(anyString()))
                .thenReturn(extracted(p + "-A", 10_000))
                .thenThrow(new GeminiException(GmailReasonCode.AI_RATE_LIMITED, "429", null));

        GmailSyncRun r = run(link, GmailSyncTrigger.INITIAL);
        // Hai email cùng lô (emailConcurrency = 2): một tạo đơn, một hoãn.
        assertThat(r.getStatus()).isEqualTo(GmailSyncRunStatus.PARTIAL);
        assertThat(r.getErrorCode()).isEqualTo("AI_RATE_LIMITED");
        assertThat(count("SELECT count(*) FROM gmail_messages WHERE family_id = ? AND status = 'PENDING' AND attempts = 0", fam))
                .isEqualTo(1);
        assertThat(r.getPendingCount()).isEqualTo(1);
    }

    @Test
    void failedEmail_isRetriedAtMostThreeTimes_thenNeedsUser() {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        String id = "s4-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(id);
        when(gemini.extract(anyString())).thenThrow(new GeminiException(GmailReasonCode.EXTRACT_FAILED, "x", null));

        // (k) Lần đầu lỗi: attempts = 1, còn lượt tự xử lý, chưa "cần bạn xử lý".
        run(link, GmailSyncTrigger.INITIAL);
        assertThat(count("SELECT attempts FROM gmail_messages WHERE family_id = ?", fam)).isEqualTo(1);
        assertThat(messageRepo.countExhausted(fam, 3)).isZero();

        run(link, GmailSyncTrigger.AUTO);
        run(link, GmailSyncTrigger.AUTO);
        assertThat(count("SELECT attempts FROM gmail_messages WHERE family_id = ?", fam)).isEqualTo(3);
        assertThat(messageRepo.countExhausted(fam, 3)).isEqualTo(1);

        // Lượt thứ 4 không gọi AI cho email này nữa: tổng cộng 3 lần.
        run(link, GmailSyncTrigger.AUTO);
        verify(gemini, times(3)).extract(anyString());
        assertThat(linkStatus(link)).isEqualTo("ACTIVE");
    }

    @Test
    void temporaryError_keepsLink_andMarksTempError() {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        when(google.listMessageIds(anyString(), anyString(), anyInt(), anyBoolean()))
                .thenThrow(new GoogleApiException(GoogleApiException.Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE, "503"));

        GmailSyncRun r = run(link, GmailSyncTrigger.AUTO);
        assertThat(r.getStatus()).isEqualTo(GmailSyncRunStatus.FAILED);
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ?", link)).isEqualTo(1);
        assertThat(linkStatus(link)).isEqualTo("TEMP_ERROR");
        assertThat(count("SELECT consecutive_failures FROM gmail_account WHERE id = ?", link)).isEqualTo(1);
        assertThat(accountRepo.findDueIds()).doesNotContain(link); // đã hẹn lượt sau theo chu kỳ
    }

    @Test
    void revokedAccess_needsReconnect_andStopsAutoSync() {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        // expiry là timestamp không múi giờ (Hibernate đọc theo UTC): dùng mốc chắc chắn đã qua.
        jdbc.update("UPDATE gmail_account SET expiry = timestamp '2000-01-01 00:00' WHERE id = ?", link);
        when(google.refresh(anyString()))
                .thenThrow(new GoogleApiException(GoogleApiException.Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED, "invalid_grant"));

        GmailSyncRun r = run(link, GmailSyncTrigger.AUTO);
        assertThat(r.getStatus()).isEqualTo(GmailSyncRunStatus.FAILED);
        assertThat(linkStatus(link)).isEqualTo("NEEDS_RECONNECT");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ?", link)).isEqualTo(1);
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE id = ?", link);
        assertThat(accountRepo.findDueIds()).doesNotContain(link);
    }

    @Test
    void unlinkDuringRun_cancelsRun_keepsCreatedOrders() throws Exception {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        String p = "s5-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(p + "a", p + "b", p + "c", p + "d");
        CountDownLatch firstBatchDone = new CountDownLatch(1);
        CountDownLatch linkDeleted = new CountDownLatch(1);
        AtomicReference<Integer> calls = new AtomicReference<>(0);
        when(gemini.extract(anyString())).thenAnswer(inv -> {
            int n;
            synchronized (calls) {
                n = calls.get() + 1;
                calls.set(n);
            }
            if (n == 2) {
                firstBatchDone.countDown();
            }
            return extracted(p + "-" + n, 10_000);
        });
        jdbc.update("UPDATE gmail_account SET next_sync_at = now() - interval '1 minute' WHERE id = ?", link);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Optional<GmailSyncRun>> f = pool.submit(() -> sync.runSync(link, GmailSyncTrigger.AUTO, null));
            assertThat(firstBatchDone.await(20, TimeUnit.SECONDS)).isTrue();
            // Hủy liên kết như GmailLinkService.unlink (xóa dòng; email / lượt giữ lại với link_id = NULL).
            jdbc.update("DELETE FROM gmail_account WHERE id = ?", link);
            linkDeleted.countDown();
            GmailSyncRun r = f.get(30, TimeUnit.SECONDS).orElseThrow();
            assertThat(r.getStatus()).isEqualTo(GmailSyncRunStatus.CANCELLED);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("SELECT count(*) FROM orders WHERE family_id = ?", fam)).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM gmail_messages WHERE family_id = ? AND link_id IS NULL", fam)).isEqualTo(4);
    }

    @Test
    void emailImportedBefore009_isDuplicate_andCountedForMailbox() {
        UUID fam = newFamily();
        String box = mailbox();
        Long link = newLink(fam, box);
        String id = "s6-" + UUID.randomUUID().toString().substring(0, 6);
        jdbc.update("INSERT INTO orders (family_id, order_id, total_payment, email_id) VALUES (?, ?, 99000, ?)",
                fam, id + "-OLD", id);
        stubMails(id);

        GmailSyncRun r = run(link, GmailSyncTrigger.INITIAL);
        assertThat(r.getCreatedCount()).isZero();
        assertThat(r.getSkippedCount()).isEqualTo(1);
        verify(gemini, never()).extract(anyString());
        assertThat(count("SELECT count(*) FROM gmail_messages WHERE family_id = ? AND status = 'DUPLICATE'", fam)).isEqualTo(1);
        assertThat(messageRepo.countOrdersImported(fam)).singleElement()
                .satisfies(row -> assertThat(row.getTotal()).isEqualTo(1));
    }

    @Test
    void uniqueIndexViolation_becomesDuplicate_inFreshTransaction() {
        UUID fam = newFamily();
        Long link = newLink(fam, mailbox());
        String id = "s7-" + UUID.randomUUID().toString().substring(0, 6);
        stubMails(id);
        // Trong lúc AI "đọc" email, một đơn khác có cùng email_id được ghi (giả lập ghi song song).
        when(gemini.extract(anyString())).thenAnswer(inv -> {
            jdbc.update("INSERT INTO orders (family_id, order_id, total_payment, email_id) VALUES (?, ?, 1000, ?)",
                    fam, id + "-RACE", id);
            return extracted(id + "-NEW", 20_000);
        });

        GmailSyncRun r = run(link, GmailSyncTrigger.INITIAL);
        assertThat(r.getStatus()).isEqualTo(GmailSyncRunStatus.SUCCESS);
        assertThat(r.getFailedCount()).isZero();
        assertThat(count("SELECT count(*) FROM orders WHERE family_id = ? AND email_id = ?", fam, id)).isEqualTo(1);
        Integer raceOrder = jdbc.queryForObject("SELECT id FROM orders WHERE family_id = ? AND email_id = ?", Integer.class, fam, id);
        assertThat(jdbc.queryForObject("SELECT order_id FROM gmail_messages WHERE family_id = ?", Integer.class, fam))
                .isEqualTo(raceOrder);
        assertThat(count("SELECT count(*) FROM gmail_messages WHERE family_id = ? AND status = 'DUPLICATE'", fam)).isEqualTo(1);
    }
}
