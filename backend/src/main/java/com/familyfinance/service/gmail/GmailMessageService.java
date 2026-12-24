package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.entity.GmailSyncRunItem;
import com.familyfinance.domain.enumtype.*;
import com.familyfinance.dto.gmail.GmailMessageDTO;
import com.familyfinance.dto.gmail.RetryResultDTO;
import com.familyfinance.mapper.GmailMapper;
import com.familyfinance.mapper.GmailMapper.MessageExtras;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailMessageRepo;
import com.familyfinance.repository.GmailSyncRunItemRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.gmail.GmailMessageProcessor.ProcessOutcome;
import com.familyfinance.service.google.GoogleApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/** 009 US2 (FR-024): danh sách "Email lỗi", "Thử lại", "Bỏ qua". */
@Slf4j
@Service
@RequiredArgsConstructor
public class GmailMessageService {

    private final GmailMessageRepo messageRepo;
    private final GmailAccountRepo gmailAccountRepo;
    private final GmailSyncRunItemRepo itemRepo;
    private final GmailSyncService syncService;
    private final GmailTokenService tokenService;
    private final GmailMessageProcessor processor;
    private final GmailSyncProperties props;
    private final FamilyContext familyContext;
    private final GmailMapper mapper;

    /** "Email lỗi" của gia đình: "Cần bạn xử lý" trước, rồi mới nhất trước. */
    public List<GmailMessageDTO> listFailed(Long linkId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Map<Long, Boolean> usable = new HashMap<>();
        for (GmailAccount a : gmailAccountRepo.findByFamilyIdOrderByLinkedAtAsc(familyId)) {
            usable.put(a.getId(), a.getStatus() != GmailLinkStatus.NEEDS_RECONNECT);
        }
        return messageRepo.findFailed(familyId, linkId).stream()
                .map(m -> toDto(m, m.getLinkId() != null && usable.getOrDefault(m.getLinkId(), false)))
                .sorted(Comparator.comparing(GmailMessageDTO::isNeedsUser).reversed()
                        .thenComparing(GmailMessageDTO::getReceivedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /**
     * Xử lý lại ngay một email lỗi, trong request, dưới lease của hộp thư; ghi thành lượt RETRY. Không tính vào giới
     * hạn tự xử lý. Vẫn lỗi thì trả outcome = FAILED (không phải lỗi HTTP).
     */
    public RetryResultDTO retry(Long messageId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        GmailMessage msg = requireFailed(messageId, familyId);
        GmailAccount link = msg.getLinkId() == null ? null : gmailAccountRepo.findByIdAndFamilyId(msg.getLinkId(), familyId).orElse(null);
        if (link == null || link.getStatus() == GmailLinkStatus.NEEDS_RECONNECT) {
            throw new BusinessException("GMAIL_LINK_NEEDS_RECONNECT", "Hộp thư cần kết nối lại trước khi thử lại email");
        }
        GmailSyncRun run = syncService.acquire(link, GmailSyncTrigger.RETRY, familyContext.getCurrentUserId())
                .orElseThrow(() -> new BusinessException("GMAIL_SYNC_RUNNING", "Hộp thư đang được đồng bộ, vui lòng thử lại sau"));
        ProcessOutcome outcome;
        try {
            String token = tokenService.freshAccessToken(link).accessToken();
            outcome = processor.process(token, msg, false);
            run.setFoundCount(1);
            switch (outcome.outcome()) {
                case ORDER_CREATED -> run.setCreatedCount(1);
                case DUPLICATE -> run.setSkippedCount(1);
                case FAILED -> run.setFailedCount(1);
                case DEFERRED -> { }
            }
            itemRepo.save(GmailSyncRunItem.builder()
                    .runId(run.getId()).messageRef(msg.getId()).outcome(outcome.outcome())
                    .reasonCode(outcome.reasonCode() == null ? null : outcome.reasonCode().name())
                    .orderId(outcome.orderId()).autoAttached(outcome.autoAttached()).processedAt(Instant.now())
                    .build());
            syncService.finishRun(run, outcome.outcome() == GmailRunItemOutcome.DEFERRED
                    ? GmailSyncRunStatus.PARTIAL : GmailSyncRunStatus.SUCCESS, outcome.reasonCode() == GmailReasonCode.AI_RATE_LIMITED
                    ? GmailReasonCode.AI_RATE_LIMITED : null);
        } catch (GoogleApiException e) {
            syncService.finishRun(run, GmailSyncRunStatus.FAILED, e.getReasonCode());
            if (e.isAuthRevoked()) {
                // T099: thẻ phải chuyển "Cần kết nối lại" như khi lượt đồng bộ gặp cùng lỗi (FR-021).
                syncService.markNeedsReconnect(link.getId(), e.getReasonCode());
                throw new BusinessException("GMAIL_LINK_NEEDS_RECONNECT", e.getReasonCode().message);
            }
            outcome = processor.fail(msg, GmailReasonCode.EMAIL_FETCH_FAILED, false);
        } catch (RuntimeException e) {
            // T099: lỗi không lường trước — đóng lượt RETRY để nhật ký không kẹt "Đang chạy".
            log.error("Gmail: thử lại email {} lỗi", msg.getId(), e);
            syncService.finishRun(run, GmailSyncRunStatus.FAILED, GmailReasonCode.SYNC_ERROR);
            throw e;
        } finally {
            gmailAccountRepo.releaseLease(link.getId(), run.getId());
        }
        GmailMessage fresh = messageRepo.findById(msg.getId()).orElse(msg);
        return new RetryResultDTO(toDto(fresh, true), run.getId(), outcome.outcome(), outcome.orderId(), outcome.orderCode());
    }

    /** Đánh dấu không phải email đơn hàng; không bao giờ xử lý lại. */
    public GmailMessageDTO ignore(Long messageId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        GmailMessage msg = requireFailed(messageId, familyId);
        msg.setStatus(GmailMessageStatus.IGNORED);
        msg.setResolvedByUserId(familyContext.getCurrentUserId());
        msg.setResolvedAt(Instant.now());
        return toDto(messageRepo.save(msg), false);
    }

    /** Email phải thuộc gia đình và đang lỗi. */
    private GmailMessage requireFailed(Long id, UUID familyId) {
        GmailMessage msg = messageRepo.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> new BusinessException("GMAIL_MESSAGE_NOT_FOUND", "Không tìm thấy email"));
        if (msg.getStatus() != GmailMessageStatus.FAILED) {
            throw new BusinessException("GMAIL_MESSAGE_NOT_FAILED", "Email này không ở trạng thái lỗi");
        }
        return msg;
    }

    /** Email kèm khả năng thử lại. */
    private GmailMessageDTO toDto(GmailMessage m, boolean linkUsable) {
        return mapper.toMessageDto(m, new MessageExtras(props.getMaxAutoAttempts(), linkUsable));
    }
}
