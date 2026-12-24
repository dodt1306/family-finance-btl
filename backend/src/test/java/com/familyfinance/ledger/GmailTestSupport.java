package com.familyfinance.ledger;

import com.familyfinance.dto.OrderExtractDto;
import com.familyfinance.dto.OrderItemDto;
import com.familyfinance.service.GeminiService;
import com.familyfinance.service.google.GoogleApiClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 009: nền chung cho test tích hợp Gmail. Google và AI được thay bằng mock (không gọi mạng).
 * Liên kết được tạo thẳng bằng SQL; token còn hạn nên GmailTokenService không làm mới.
 */
abstract class GmailTestSupport extends AbstractLedgerIT {

    @MockitoBean
    protected GoogleApiClient google;

    @MockitoBean
    protected GeminiService gemini;

    /** Liên kết ACTIVE, token còn hạn 1 giờ, đến hạn đồng bộ ngay. */
    protected Long newLink(UUID familyId, String email) {
        return jdbc.queryForObject("""
                INSERT INTO gmail_account (family_id, email, access_token, refresh_token, expiry, linked_at,
                                           status, next_sync_at)
                VALUES (?, ?, 'at', 'rt', now() + interval '1 hour', now(), 'ACTIVE', now() - interval '1 minute')
                RETURNING id
                """, Long.class, familyId, email);
    }

    protected String mailbox() {
        return "me-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
    }

    /** Email Gmail (format=full) có nội dung HTML đơn giản. */
    protected static Map<String, Object> mail(String id) {
        String html = "<html><body><p>Đơn hàng " + id + " đã giao hàng thành công</p></body></html>";
        return Map.of(
                "id", id,
                "internalDate", String.valueOf(Instant.parse("2026-11-19T08:00:00Z").toEpochMilli()),
                "payload", Map.of(
                        "mimeType", "text/html",
                        "headers", List.of(Map.of("name", "Subject", "value", "Đơn hàng " + id + " đã giao hàng thành công")),
                        "body", Map.of("data", Base64.getUrlEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8)))));
    }

    /** Kết quả AI đọc đơn với mã đơn và tổng tiền cho trước. */
    protected static OrderExtractDto extracted(String orderCode, long total) {
        OrderExtractDto dto = new OrderExtractDto();
        dto.setOrderId(orderCode);
        dto.setSeller("shop");
        dto.setOrderDate(LocalDateTime.of(2026, 11, 18, 10, 0));
        dto.setTotalItemsPrice(total);
        dto.setTotalPayment(total);
        dto.setCreatedAt(LocalDateTime.now());
        OrderItemDto item = new OrderItemDto();
        item.setProductName("Sản phẩm");
        item.setQuantity(1);
        item.setPrice(total);
        dto.setItems(List.of(item));
        return dto;
    }

    protected int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
