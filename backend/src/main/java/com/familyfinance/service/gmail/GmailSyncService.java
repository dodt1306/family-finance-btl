package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.entity.GmailSyncRunItem;
import com.familyfinance.domain.entity.GmailSyncSettings;
import com.familyfinance.domain.enumtype.*;
import com.familyfinance.dto.gmail.SkippedLinkDTO;
import com.familyfinance.dto.gmail.SyncAllResultDTO;
import com.familyfinance.dto.gmail.SyncRunDTO;
import com.familyfinance.dto.gmail.UserRefDTO;
import com.familyfinance.mapper.GmailMapper;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailMessageRepo;
import com.familyfinance.repository.GmailSyncRunItemRepo;
import com.familyfinance.repository.GmailSyncRunRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.gmail.GmailMessageProcessor.ProcessOutcome;
import com.familyfinance.service.gmail.GmailTokenService.FreshToken;
import com.familyfinance.service.google.GoogleApiClient;
import com.familyfinance.service.google.GoogleApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * 009 research R5, R7, R9, R10: lõi đồng bộ Gmail.
 * <ol>
 *   <li>Giành lease của liên kết (một lượt / hộp thư, FR-019) và ghi lượt RUNNING.</li>
 *   <li>Liệt kê mã email khớp tiêu chí (mọi trang), ghi mã mới vào hàng đợi {@code gmail_messages}.</li>
 *   <li>Xử lý hàng đợi theo lô {@code emailConcurrency} email, gia hạn lease trước mỗi lô.</li>
 *   <li>Kết thúc lượt, cập nhật trạng thái liên kết, giải phóng lease.</li>
 * </ol>
 * <b>Không bao giờ xóa liên kết</b> (FR-021, SC-003): lỗi quyền → NEEDS_RECONNECT, lỗi khác → TEMP_ERROR.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GmailSyncService {

    private static final Set<GmailMessageStatus> KNOWN = EnumSet.of(
            GmailMessageStatus.ORDER_CREATED, GmailMessageStatus.DUPLICATE, GmailMessageStatus.IGNORED);
    private static final Duration BACKLOG_DELAY = Duration.ofMinutes(1);
    private static final Duration AI_RATE_LIMIT_DELAY = Duration.ofMinutes(5);

    private final GmailAccountRepo gmailAccountRepo;
    private final GmailSyncRunRepo runRepo;
    private final GmailSyncRunItemRepo itemRepo;
    private final GmailMessageRepo messageRepo;
    private final UserRepo userRepo;
    private final GmailTokenService tokenService;
    private final GoogleApiClient google;
    private final GmailMessageProcessor processor;
    private final GmailSettingsService settingsService;
    private final GmailSyncProperties props;
    private final GmailMapper mapper;
    private final FamilyContext familyContext;
    private final TransactionTemplate tx;
    /** @Qualifier được Lombok chép sang constructor (backend/lombok.config, T096). */
    @Qualifier("gmailSyncExecutor")
    private final TaskExecutor syncExecutor;
    @Qualifier("gmailEmailExecutor")
    private final TaskExecutor emailExecutor;

    /** Liên kết đã được đưa vào hàng đợi executor nhưng chưa chạy: tránh gửi trùng giữa các tick. */
    private final Set<Long> queued = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /* ======================= Lượt tự động / lượt đầu ======================= */

    /** Gửi một lượt vào executor (scheduler, callback OAuth). Không chặn; bị từ chối thì tick sau thử lại. */
    public void submit(Long linkId, GmailSyncTrigger trigger, UUID userId) {
        if (!queued.add(linkId)) {
            return;
        }
        try {
            syncExecutor.execute(() -> {
                try {
                    runSync(linkId, trigger, userId);
                } catch (RuntimeException e) {
                    log.error("Gmail: lượt đồng bộ liên kết {} lỗi không lường trước", linkId, e);
                } finally {
                    queued.remove(linkId);
                }
            });
        } catch (TaskRejectedException e) {
            queued.remove(linkId);
            log.warn("Gmail: hàng đợi đồng bộ đầy, bỏ qua liên kết {} ở tick này", linkId);
        }
    }

    /**
     * Chạy một lượt ngay trong luồng hiện tại. Trả rỗng khi không chạy (đang có lượt khác, không đến hạn, liên kết
     * không còn).
     * <ul>
     *   <li>AUTO chỉ chạy khi liên kết còn đến hạn (tránh chạy thừa khi tick gửi trùng).</li>
     *   <li>INITIAL chạy ngay sau khi liên kết, kể cả khi gia đình tắt tự động đồng bộ (FR-012); chỉ khi liên kết
     *       chưa từng đồng bộ thành công, nếu không thì xét như AUTO.</li>
     * </ul>
     */
    public Optional<GmailSyncRun> runSync(Long linkId, GmailSyncTrigger trigger, UUID userId) {
        GmailAccount link = gmailAccountRepo.findById(linkId).orElse(null);
        if (link == null || link.getStatus() == GmailLinkStatus.NEEDS_RECONNECT) {
            return Optional.empty();
        }
        GmailSyncTrigger effective = trigger == GmailSyncTrigger.INITIAL && link.getLastSuccessAt() != null
                ? GmailSyncTrigger.AUTO : trigger;
        if (effective == GmailSyncTrigger.AUTO && !isDue(link)) {
            return Optional.empty();
        }
        return acquire(link, effective, userId).map(this::execute);
    }

    /** Hộp thư đã đến hạn đồng bộ tự động chưa. */
    private boolean isDue(GmailAccount link) {
        GmailSyncSettings s = settingsService.effective(link.getFamilyId());
        return s.isAutoSyncEnabled() && !link.isPaused()
                && link.getStatus() != GmailLinkStatus.NEEDS_RECONNECT
                && link.getNextSyncAt() != null && !link.getNextSyncAt().isAfter(Instant.now());
    }

    /* ======================= Đồng bộ ngay (US2) ======================= */

    /**
     * "Đồng bộ ngay" một hộp thư (chạy cả khi tạm dừng). Đang có lượt → trả lượt đó với joined = true (FR-019).
     * Lượt mới được ghi RUNNING trước khi trả về, rồi chạy nền (research R6).
     */
    public SyncRunDTO startManual(Long linkId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        GmailAccount link = gmailAccountRepo.findByIdAndFamilyId(linkId, familyId)
                .orElseThrow(() -> new BusinessException("GMAIL_LINK_NOT_FOUND", "Không tìm thấy liên kết Gmail"));
        if (link.getStatus() == GmailLinkStatus.NEEDS_RECONNECT) {
            throw new BusinessException("GMAIL_LINK_NEEDS_RECONNECT", "Hộp thư cần kết nối lại trước khi đồng bộ");
        }
        return startFor(link, familyContext.getCurrentUserId());
    }

    /** "Đồng bộ tất cả": mọi hộp thư của gia đình; hộp thư cần kết nối lại bị bỏ qua kèm lý do. */
    public SyncAllResultDTO startManualAll() {
        UUID familyId = familyContext.getCurrentFamilyId();
        UUID userId = familyContext.getCurrentUserId();
        List<SyncRunDTO> runs = new ArrayList<>();
        List<SkippedLinkDTO> skipped = new ArrayList<>();
        for (GmailAccount link : gmailAccountRepo.findByFamilyIdOrderByLinkedAtAsc(familyId)) {
            if (link.getStatus() == GmailLinkStatus.NEEDS_RECONNECT) {
                GmailReasonCode reason = Optional.ofNullable(GmailReasonCode.parse(link.getLastErrorCode()))
                        .orElse(GmailReasonCode.GOOGLE_ACCESS_REVOKED);
                skipped.add(new SkippedLinkDTO(link.getId(), mapper.toReason(reason)));
                continue;
            }
            runs.add(startFor(link, userId));
        }
        return new SyncAllResultDTO(runs, skipped);
    }

    /** Bắt đầu đồng bộ một hộp thư; đang chạy thì trả về lượt hiện tại. */
    private SyncRunDTO startFor(GmailAccount link, UUID userId) {
        Optional<GmailSyncRun> acquired = acquire(link, GmailSyncTrigger.MANUAL, userId);
        if (acquired.isEmpty()) {
            UUID active = gmailAccountRepo.findActiveRunId(link.getId());
            GmailSyncRun running = active == null ? null : runRepo.findById(active).orElse(null);
            if (running == null) {
                // Lease vừa được giải phóng giữa hai câu lệnh: thử giành lại một lần.
                acquired = acquire(link, GmailSyncTrigger.MANUAL, userId);
                if (acquired.isEmpty()) {
                    throw new BusinessException("GMAIL_SYNC_RUNNING", "Hộp thư đang được đồng bộ, vui lòng thử lại sau");
                }
            } else {
                SyncRunDTO dto = mapper.toRunDto(running, userRef(running.getFamilyId(), running.getTriggeredByUserId()));
                dto.setJoined(true);
                return dto;
            }
        }
        GmailSyncRun run = acquired.get();
        try {
            syncExecutor.execute(() -> {
                try {
                    execute(run);
                } catch (RuntimeException e) {
                    log.error("Gmail: lượt thủ công {} lỗi không lường trước", run.getId(), e);
                }
            });
        } catch (TaskRejectedException e) {
            finishRun(run, GmailSyncRunStatus.CANCELLED, GmailReasonCode.SYNC_ERROR);
            gmailAccountRepo.releaseLease(run.getLinkId(), run.getId());
            throw new BusinessException("GMAIL_SYNC_RUNNING", "Máy chủ đang bận đồng bộ, vui lòng thử lại sau");
        }
        return mapper.toRunDto(run, userRef(run.getFamilyId(), userId));
    }

    /* ======================= Lease + lượt ======================= */

    /** Giành lease và ghi lượt RUNNING. Rỗng nếu hộp thư đang có lượt khác. */
    public Optional<GmailSyncRun> acquire(GmailAccount link, GmailSyncTrigger trigger, UUID userId) {
        UUID previous = gmailAccountRepo.findById(link.getId()).map(GmailAccount::getCurrentRunId).orElse(null);
        UUID runId = UUID.randomUUID();
        if (gmailAccountRepo.tryAcquireLease(link.getId(), runId, props.getLeaseMinutes()) == 0) {
            return Optional.empty();
        }
        if (previous != null) {
            runRepo.cancelIfRunning(previous); // lượt cũ chết giữa chừng (lease hết hạn)
        }
        Instant now = Instant.now();
        GmailSyncRun run = GmailSyncRun.builder()
                .id(runId)
                .familyId(link.getFamilyId())
                .linkId(link.getId())
                .mailboxEmail(link.getEmail())
                .trigger(trigger)
                .triggeredByUserId(userId)
                .status(GmailSyncRunStatus.RUNNING)
                .startedAt(now)
                .build();
        runRepo.save(run);
        updateLink(link.getId(), a -> a.setLastSyncStartedAt(now));
        return Optional.of(run);
    }

    /** Thân một lượt đã giữ lease. Luôn giải phóng lease khi kết thúc. */
    public GmailSyncRun execute(GmailSyncRun run) {
        Long linkId = run.getLinkId();
        try {
            GmailAccount link = gmailAccountRepo.findById(linkId).orElse(null);
            if (link == null) {
                return finishRun(run, GmailSyncRunStatus.CANCELLED, GmailReasonCode.LEASE_LOST);
            }
            GmailSyncSettings settings = settingsService.effective(link.getFamilyId());
            return body(run, link, settings);
        } finally {
            gmailAccountRepo.releaseLease(linkId, run.getId());
        }
    }

    /** Thân một lượt đồng bộ: lấy token, liệt kê email, xử lý từng email. */
    private GmailSyncRun body(GmailSyncRun run, GmailAccount link, GmailSyncSettings settings) {
        try {
            FreshToken token = tokenService.freshAccessToken(link);
            String mailbox = ensureMailbox(run, link, token);

            // 1. Liệt kê (research R7).
            String query = GmailQueryBuilder.build(run.getTrigger(), link.getLastListedAt(), settings.getInitialLookbackDays());
            List<String> ids = google.listMessageIds(token.accessToken(), query, props.getMaxListIds(), token.refreshed());
            run.setFoundCount(ids.size());
            run.setSkippedCount(enqueue(link, mailbox, ids));
            Instant listedAt = run.getStartedAt();
            updateLink(link.getId(), a -> a.setLastListedAt(listedAt));
            runRepo.save(run);

            // 2. Hàng đợi.
            List<GmailMessage> queue = messageRepo.findQueue(link.getFamilyId(), mailbox,
                    props.getMaxAutoAttempts(), props.getMaxProcessPerRun());
            GmailReasonCode stop = processQueue(run, link, token.accessToken(), queue);
            if (stop == GmailReasonCode.LEASE_LOST) {
                return finishRun(run, GmailSyncRunStatus.CANCELLED, GmailReasonCode.LEASE_LOST);
            }

            // 3. Kết thúc.
            run.setPendingCount((int) messageRepo.countByFamilyIdAndMailboxEmailAndStatus(
                    link.getFamilyId(), mailbox, GmailMessageStatus.PENDING));
            GmailReasonCode partial = stop != null ? stop
                    : run.getPendingCount() > 0 ? GmailReasonCode.BACKLOG_REMAINING : null;
            GmailSyncRunStatus status = partial == null ? GmailSyncRunStatus.SUCCESS : GmailSyncRunStatus.PARTIAL;
            finishRun(run, status, partial);
            Duration delay = partial == GmailReasonCode.AI_RATE_LIMITED ? AI_RATE_LIMIT_DELAY
                    : partial == GmailReasonCode.BACKLOG_REMAINING ? BACKLOG_DELAY
                    : Duration.ofMinutes(settings.getIntervalMinutes());
            markLinkSuccess(link.getId(), run, delay);
            return run;
        } catch (GoogleApiException e) {
            return failLink(run, link, settings, e.isAuthRevoked(), e.getReasonCode());
        } catch (RuntimeException e) {
            log.error("Gmail: lượt {} của liên kết {} lỗi", run.getId(), link.getId(), e);
            return failLink(run, link, settings, false, GmailReasonCode.SYNC_ERROR);
        }
    }

    /** Liên kết cũ chưa có địa chỉ: đọc từ Google (một địa chỉ chỉ thuộc một liên kết, FR-010). */
    private String ensureMailbox(GmailSyncRun run, GmailAccount link, FreshToken token) {
        if (link.getEmail() != null) {
            return link.getEmail();
        }
        String profile = google.getProfileEmail(token.accessToken(), token.refreshed());
        if (profile == null || profile.isBlank()) {
            throw new GoogleApiException(GoogleApiException.Kind.TEMPORARY, GmailReasonCode.GOOGLE_UNAVAILABLE, "không có địa chỉ");
        }
        String email = profile.trim().toLowerCase(Locale.ROOT);
        Optional<GmailAccount> other = gmailAccountRepo.findByEmailIgnoreCase(email);
        if (other.isPresent() && !other.get().getId().equals(link.getId())) {
            throw new GoogleApiException(GoogleApiException.Kind.AUTH_REVOKED, GmailReasonCode.GOOGLE_ACCESS_REVOKED,
                    "địa chỉ đã thuộc liên kết khác");
        }
        updateLink(link.getId(), a -> a.setEmail(email));
        link.setEmail(email);
        run.setMailboxEmail(email);
        return email;
    }

    /** Ghi mã mới vào hàng đợi; trả số email đã biết từ trước (đã nhập / trùng / bỏ qua). */
    private int enqueue(GmailAccount link, String mailbox, List<String> ids) {
        int known = 0;
        for (int i = 0; i < ids.size(); i += 500) {
            List<String> chunk = ids.subList(i, Math.min(ids.size(), i + 500));
            Map<String, GmailMessage> existing = new HashMap<>();
            for (GmailMessage m : messageRepo.findByFamilyIdAndMailboxEmailAndMessageIdIn(link.getFamilyId(), mailbox, chunk)) {
                existing.put(m.getMessageId(), m);
            }
            for (String id : chunk) {
                GmailMessage m = existing.get(id);
                if (m == null) {
                    messageRepo.insertPending(link.getFamilyId(), mailbox, id, link.getId());
                } else if (KNOWN.contains(m.getStatus())) {
                    known++;
                }
            }
        }
        return known;
    }

    /**
     * Xử lý hàng đợi theo lô. Trả lý do dừng sớm: AI_RATE_LIMITED, LEASE_LOST, hoặc null nếu xử lý hết.
     * Lỗi quyền Google trong lúc tải email được ném tiếp để lượt chuyển liên kết sang "Cần kết nối lại".
     */
    private GmailReasonCode processQueue(GmailSyncRun run, GmailAccount link, String accessToken, List<GmailMessage> queue) {
        int batch = Math.max(1, props.getEmailConcurrency());
        for (int i = 0; i < queue.size(); i += batch) {
            if (gmailAccountRepo.renewLease(link.getId(), run.getId(), props.getLeaseMinutes()) == 0) {
                return GmailReasonCode.LEASE_LOST;
            }
            List<GmailMessage> slice = queue.subList(i, Math.min(queue.size(), i + batch));
            List<CompletableFuture<ProcessOutcome>> futures = slice.stream()
                    .map(m -> CompletableFuture.supplyAsync(() -> processor.process(accessToken, m, true), emailExecutor))
                    .toList();
            boolean stopForAi = false;
            GoogleApiException authError = null;
            for (int k = 0; k < slice.size(); k++) {
                ProcessOutcome outcome;
                try {
                    outcome = futures.get(k).join();
                } catch (CompletionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof GoogleApiException g && g.isAuthRevoked()) {
                        authError = g;
                        continue;
                    }
                    log.warn("Gmail: lỗi khi xử lý email {}", slice.get(k).getId(), cause);
                    outcome = processor.fail(slice.get(k), GmailReasonCode.SYNC_ERROR, true);
                }
                record(run, slice.get(k), outcome);
                stopForAi |= outcome.stopRun();
            }
            runRepo.save(run); // tiến độ cho giao diện đang hỏi trạng thái
            if (authError != null) {
                throw authError;
            }
            if (stopForAi) {
                return GmailReasonCode.AI_RATE_LIMITED;
            }
        }
        return null;
    }

    /** Cộng bộ đếm và ghi kết quả của một email. */
    private void record(GmailSyncRun run, GmailMessage msg, ProcessOutcome o) {
        switch (o.outcome()) {
            case ORDER_CREATED -> run.setCreatedCount(run.getCreatedCount() + 1);
            case DUPLICATE -> run.setSkippedCount(run.getSkippedCount() + 1);
            case FAILED -> run.setFailedCount(run.getFailedCount() + 1);
            case DEFERRED -> { /* không đếm: email quay lại hàng đợi */ }
        }
        itemRepo.save(GmailSyncRunItem.builder()
                .runId(run.getId())
                .messageRef(msg.getId())
                .outcome(o.outcome())
                .reasonCode(o.reasonCode() == null ? null : o.reasonCode().name())
                .orderId(o.orderId())
                .autoAttached(o.autoAttached())
                .processedAt(Instant.now())
                .build());
    }

    /* ======================= Kết thúc ======================= */

    /** Đóng lượt (không đụng liên kết). */
    public GmailSyncRun finishRun(GmailSyncRun run, GmailSyncRunStatus status, GmailReasonCode error) {
        run.setStatus(status);
        run.setFinishedAt(Instant.now());
        run.setErrorCode(error == null ? null : error.name());
        run.setHasChanges(run.getCreatedCount() + run.getFailedCount() > 0 || status != GmailSyncRunStatus.SUCCESS);
        return runRepo.save(run);
    }

    /** Ghi nhận thành công và hẹn lần đồng bộ sau. */
    private void markLinkSuccess(Long linkId, GmailSyncRun run, Duration nextDelay) {
        Instant now = Instant.now();
        updateLink(linkId, a -> {
            a.setLastSyncFinishedAt(run.getFinishedAt());
            a.setLastSyncStatus(run.getStatus().name());
            a.setLastSuccessAt(now);
            if (a.getStatus() != GmailLinkStatus.NEEDS_RECONNECT) {
                a.setStatus(GmailLinkStatus.ACTIVE);
            }
            a.setConsecutiveFailures(0);
            a.setLastErrorCode(null);
            a.setLastErrorAt(null);
            a.setNextSyncAt(now.plus(nextDelay));
        });
    }

    /** Kết thúc lượt lỗi; mất quyền thì yêu cầu kết nối lại. */
    private GmailSyncRun failLink(GmailSyncRun run, GmailAccount link, GmailSyncSettings settings,
                                  boolean authRevoked, GmailReasonCode reason) {
        finishRun(run, GmailSyncRunStatus.FAILED, reason);
        Instant now = Instant.now();
        updateLink(link.getId(), a -> {
            a.setLastSyncFinishedAt(run.getFinishedAt());
            a.setLastSyncStatus(GmailSyncRunStatus.FAILED.name());
            a.setLastErrorCode(reason.name());
            a.setLastErrorAt(now);
            if (authRevoked) {
                a.setStatus(GmailLinkStatus.NEEDS_RECONNECT);
            } else {
                a.setStatus(GmailLinkStatus.TEMP_ERROR);
                a.setConsecutiveFailures(a.getConsecutiveFailures() + 1);
                a.setNextSyncAt(now.plus(Duration.ofMinutes(settings.getIntervalMinutes())));
            }
        });
        return run;
    }

    /**
     * Quyền Google bị thu hồi phát hiện ngoài lượt đồng bộ (ví dụ "Thử lại" một email, T099): liên kết chuyển
     * "Cần kết nối lại", ngừng tự đồng bộ, không bị xóa (FR-021).
     */
    public void markNeedsReconnect(Long linkId, GmailReasonCode reason) {
        Instant now = Instant.now();
        updateLink(linkId, a -> {
            a.setStatus(GmailLinkStatus.NEEDS_RECONNECT);
            a.setLastErrorCode(reason.name());
            a.setLastErrorAt(now);
        });
    }

    /** Cập nhật liên kết trên bản đọc mới trong transaction riêng (chỉ ghi cột đã đổi: @DynamicUpdate). */
    private void updateLink(Long linkId, Consumer<GmailAccount> change) {
        tx.executeWithoutResult(s -> gmailAccountRepo.findById(linkId).ifPresent(change));
    }

    /** Tên người kích hoạt. */
    private UserRefDTO userRef(UUID familyId, UUID userId) {
        if (userId == null) {
            return null;
        }
        return UserRefDTO.of(userId, userRepo.displayRefsInFamily(familyId, List.of(userId)));
    }
}
