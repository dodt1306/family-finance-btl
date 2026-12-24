package com.familyfinance.gmail;

import com.familyfinance.service.gmail.GmailBodyExtractor;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 009 T035 (research R17): tách nội dung / tiêu đề / ngày nhận từ email Gmail. JUnit thuần. */
class GmailBodyExtractorTest {

    private static String b64(String s) {
        return Base64.getUrlEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, Object> part(String mime, String data) {
        return Map.of("mimeType", mime, "body", Map.of("data", b64(data)));
    }

    @Test
    void findsHtmlInsideNestedMultipart() {
        Map<String, Object> alternative = Map.of("mimeType", "multipart/alternative",
                "parts", List.of(part("text/plain", "plain"), part("text/html", "<b>Đơn hàng</b>")));
        Map<String, Object> related = Map.of("mimeType", "multipart/related",
                "parts", List.of(alternative, Map.of("mimeType", "image/png", "body", Map.of())));
        Map<String, Object> message = Map.of("payload", Map.of("mimeType", "multipart/mixed", "parts", List.of(related)));

        assertThat(GmailBodyExtractor.body(message)).isEqualTo("<b>Đơn hàng</b>");
    }

    @Test
    void fallsBackToPlainText() {
        Map<String, Object> message = Map.of("payload", Map.of("mimeType", "multipart/alternative",
                "parts", List.of(part("text/plain", "chỉ có chữ"))));
        assertThat(GmailBodyExtractor.body(message)).isEqualTo("chỉ có chữ");
    }

    @Test
    void emptyPayloadReturnsNull() {
        assertThat(GmailBodyExtractor.body(Map.of())).isNull();
        assertThat(GmailBodyExtractor.body(Map.of("payload", Map.of("mimeType", "text/html", "body", Map.of())))).isNull();
    }

    @Test
    void readsSubjectAndReceivedAt() {
        Map<String, Object> message = Map.of(
                "internalDate", "1763600000000",
                "payload", Map.of("headers", List.of(
                        Map.of("name", "Subject", "value", "Đơn hàng 123 đã giao hàng thành công"),
                        Map.of("name", "Date", "value", "Thu, 20 Nov 2026 08:00:00 +0700"))));
        assertThat(GmailBodyExtractor.subject(message)).isEqualTo("Đơn hàng 123 đã giao hàng thành công");
        assertThat(GmailBodyExtractor.receivedAt(message)).isEqualTo(Instant.ofEpochMilli(1763600000000L));

        Map<String, Object> noInternal = Map.of("payload", Map.of("headers",
                List.of(Map.of("name", "Date", "value", "Thu, 20 Nov 2026 08:00:00 +0700"))));
        assertThat(GmailBodyExtractor.receivedAt(noInternal)).isEqualTo(Instant.parse("2026-11-20T01:00:00Z"));
    }
}
