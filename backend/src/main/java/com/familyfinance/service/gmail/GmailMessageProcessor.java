package com.familyfinance.service.gmail;

import com.familyfinance.common.ShopeeParser;
import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.entity.Order;
import com.familyfinance.domain.enumtype.GmailMessageStatus;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import com.familyfinance.dto.OrderExtractDto;
import com.familyfinance.mapper.OrderEntityMapper;
import com.familyfinance.repository.GmailMessageRepo;
import com.familyfinance.repository.OrderRepo;
import com.familyfinance.service.AutoConfigService;
import com.familyfinance.service.GeminiException;
import com.familyfinance.service.GeminiService;
import com.familyfinance.service.LiabilityService;
import com.familyfinance.service.google.GoogleApiClient;
import com.familyfinance.service.google.GoogleApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 009 research R8, R9: xử lý một email đơn hàng — tải, đọc bằng AI, chống trùng, tạo đơn, tự gắn khoản nợ.
 * Gọi AI nằm ngoài transaction; tạo đơn và cập nhật trạng thái email nằm trong cùng một transaction.
 * Chỉ ném {@link GoogleApiException} loại AUTH_REVOKED (lượt phải dừng); mọi lỗi khác thành kết quả FAILED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GmailMessageProcessor {

    static final String AUTO_CONFIG_TYPE = "SHOPEE";
    private static final Object AUTO_ATTACH_LOCK = new Object();

    private final GoogleApiClient google;
    private final GeminiService gemini;
    private final OrderRepo orderRepo;
    private final OrderEntityMapper orderEntityMapper;
    private final GmailMessageRepo messageRepo;
    private final AutoConfigService autoConfigService;
    private final LiabilityService liabilityService;
    private final TransactionTemplate tx;

    /** Kết quả xử lý một email. stopRun = dịch vụ AI quá tải, lượt nên dừng nhận email mới. */
    public record ProcessOutcome(GmailRunItemOutcome outcome, GmailReasonCode reasonCode, Integer orderId,
                                 String orderCode, Boolean autoAttached, boolean stopRun) {

        static ProcessOutcome failed(GmailReasonCode reason) {
            return new ProcessOutcome(GmailRunItemOutcome.FAILED, reason, null, null, null, false);
        }
    }

    /**
     * @param automatic true với lượt tự động / thủ công (tăng attempts khi lỗi); false với "Thử lại" từng email.
     */
    public ProcessOutcome process(String accessToken, GmailMessage msg, boolean automatic) {
        UUID familyId = msg.getFamilyId();
        String messageId = msg.getMessageId();

        // 1. Đơn đã nhập từ email này (kể cả trước 009).
        Optional<Order> existing = orderRepo.findFirstByFamilyIdAndEmailId(familyId, messageId);
        if (existing.isPresent()) {
            return done(msg, GmailMessageStatus.DUPLICATE, existing.get());
        }

        // 2. Tải email.
        Map<String, Object> message;
        try {
            message = google.getMessage(accessToken, messageId);
        } catch (GoogleApiException e) {
            if (e.isAuthRevoked()) {
                throw e;
            }
            return fail(msg, GmailReasonCode.EMAIL_FETCH_FAILED, automatic);
        }
        msg.setSubject(GmailBodyExtractor.subject(message));
        msg.setReceivedAt(GmailBodyExtractor.receivedAt(message));

        // 3. Nội dung.
        String body = GmailBodyExtractor.body(message);
        if (body == null || body.isBlank()) {
            return fail(msg, GmailReasonCode.EMAIL_BODY_EMPTY, automatic);
        }

        // 4. AI đọc đơn (ngoài transaction).
        OrderExtractDto dto;
        try {
            dto = gemini.extract(ShopeeParser.optimizeForAi(body));
        } catch (GeminiException e) {
            if (e.getReason() == GmailReasonCode.AI_RATE_LIMITED) {
                return defer(msg);
            }
            return fail(msg, e.getReason(), automatic);
        } catch (Exception e) {
            log.warn("Gmail: không đọc được email {} ({})", messageId, e.getClass().getSimpleName());
            return fail(msg, GmailReasonCode.EXTRACT_FAILED, automatic);
        }

        // 5. Đủ dữ liệu tối thiểu.
        if (dto == null || dto.getOrderId() == null || dto.getOrderId().isBlank()
                || dto.getTotalPayment() == null || dto.getTotalPayment() <= 0) {
            return fail(msg, GmailReasonCode.EXTRACT_INCOMPLETE, automatic);
        }

        // 6. Tạo đơn + cập nhật email trong một transaction.
        Order created;
        try {
            created = tx.execute(s -> {
                Optional<Order> byCode = orderRepo.findFirstByFamilyIdAndOrderId(familyId, dto.getOrderId());
                if (byCode.isPresent()) {
                    markDone(msg, GmailMessageStatus.DUPLICATE, byCode.get());
                    return null;
                }
                Order order = orderEntityMapper.toEntity(dto, familyId);
                order.setEmailId(messageId);
                Order saved = orderRepo.saveAndFlush(order);
                markDone(msg, GmailMessageStatus.ORDER_CREATED, saved);
                return saved;
            });
        } catch (DataIntegrityViolationException e) {
            // Trùng uq_orders_family_email: transaction trên đã rollback toàn bộ; ghi kết quả trong transaction mới.
            Optional<Order> dup = orderRepo.findFirstByFamilyIdAndEmailId(familyId, messageId);
            if (dup.isPresent()) {
                return done(msg, GmailMessageStatus.DUPLICATE, dup.get());
            }
            log.warn("Gmail: không lưu được đơn từ email {} ({})", messageId, e.getMostSpecificCause().getClass().getSimpleName());
            return fail(msg, GmailReasonCode.ORDER_SAVE_FAILED, automatic);
        } catch (RuntimeException e) {
            log.warn("Gmail: không lưu được đơn từ email {} ({})", messageId, e.getClass().getSimpleName());
            return fail(msg, GmailReasonCode.ORDER_SAVE_FAILED, automatic);
        }

        if (created == null) {
            Order byCode = orderRepo.findFirstByFamilyIdAndOrderId(familyId, dto.getOrderId()).orElse(null);
            return new ProcessOutcome(GmailRunItemOutcome.DUPLICATE, null,
                    byCode == null ? null : byCode.getId(), byCode == null ? null : byCode.getOrderId(), null, false);
        }

        // 7. Sau commit: tự gắn khoản nợ theo quy tắc của gia đình (US4). Lỗi chỉ ghi log.
        Boolean autoAttached = null;
        UUID liabilityId = autoConfigService.resolveLiabilityIdForOrder(familyId, AUTO_CONFIG_TYPE);
        if (liabilityId != null) {
            try {
                // Email xử lý song song (research R10): gắn nợ lần lượt như trước 009.
                synchronized (AUTO_ATTACH_LOCK) {
                    liabilityService.autoAttach(created, liabilityId);
                }
                autoAttached = true;
            } catch (RuntimeException e) {
                log.warn("Gmail: không tự gắn được đơn {} vào khoản nợ ({})", created.getId(), e.getMessage());
                autoAttached = false;
            }
        }
        return new ProcessOutcome(GmailRunItemOutcome.ORDER_CREATED, null, created.getId(), created.getOrderId(),
                autoAttached, false);
    }

    /** Ghi email lỗi. attempts chỉ tăng với lượt tự động (FR-024). */
    public ProcessOutcome fail(GmailMessage msg, GmailReasonCode reason, boolean automatic) {
        msg.setStatus(GmailMessageStatus.FAILED);
        msg.setReasonCode(reason.name());
        if (automatic) {
            msg.setAttempts(msg.getAttempts() + 1);
        }
        msg.setLastAttemptAt(Instant.now());
        messageRepo.save(msg);
        return ProcessOutcome.failed(reason);
    }

    /* ----------------------------------------------------------------- */

    /** AI quá tải: email về PENDING, attempts giữ nguyên, lượt nên dừng (research R9). */
    private ProcessOutcome defer(GmailMessage msg) {
        msg.setStatus(GmailMessageStatus.PENDING);
        msg.setReasonCode(GmailReasonCode.AI_RATE_LIMITED.name());
        msg.setLastAttemptAt(Instant.now());
        messageRepo.save(msg);
        return new ProcessOutcome(GmailRunItemOutcome.DEFERRED, GmailReasonCode.AI_RATE_LIMITED, null, null, null, true);
    }

    /** Lưu trạng thái thành công trong transaction riêng và trả kết quả. */
    private ProcessOutcome done(GmailMessage msg, GmailMessageStatus status, Order order) {
        tx.executeWithoutResult(s -> markDone(msg, status, order));
        GmailRunItemOutcome outcome = status == GmailMessageStatus.ORDER_CREATED
                ? GmailRunItemOutcome.ORDER_CREATED : GmailRunItemOutcome.DUPLICATE;
        return new ProcessOutcome(outcome, null, order.getId(), order.getOrderId(), null, false);
    }

    /** Cập nhật email đã xử lý xong. */
    private void markDone(GmailMessage msg, GmailMessageStatus status, Order order) {
        msg.setStatus(status);
        msg.setOrderId(order == null ? null : order.getId());
        msg.setReasonCode(null);
        msg.setLastAttemptAt(Instant.now());
        messageRepo.save(msg);
    }
}
