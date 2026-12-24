package com.familyfinance.service.gmail;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 009 research R17: tách nội dung, tiêu đề, ngày nhận từ email Gmail (format=full). Duyệt part lồng nhau
 * (email Shopee là multipart/alternative nằm trong multipart/related). Lớp thuần.
 */
public final class GmailBodyExtractor {

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private GmailBodyExtractor() {
    }

    /** Nội dung email: ưu tiên text/html, sau đó text/plain; null nếu không có. */
    public static String body(Map<String, Object> message) {
        Map<String, Object> payload = map(message == null ? null : message.get("payload"));
        if (payload == null) {
            return null;
        }
        String html = find(payload, "text/html");
        return html != null ? html : find(payload, "text/plain");
    }

    /** Tiêu đề email. */
    public static String subject(Map<String, Object> message) {
        return header(message, "Subject");
    }

    /** internalDate (ms) nếu có, ngược lại header Date (RFC 1123). */
    public static Instant receivedAt(Map<String, Object> message) {
        if (message == null) {
            return null;
        }
        Object internal = message.get("internalDate");
        if (internal != null) {
            try {
                return Instant.ofEpochMilli(Long.parseLong(internal.toString()));
            } catch (NumberFormatException ignored) {
                // thử header Date
            }
        }
        String date = header(message, "Date");
        if (date == null) {
            return null;
        }
        try {
            // Bỏ chú thích "(UTC)" cuối và tên thứ đầu dòng: header thật đôi khi ghi sai thứ, bộ đọc RFC 1123 sẽ từ chối.
            String cleaned = date.replaceAll("\\s*\\(.*\\)$", "").replaceFirst("^[A-Za-z]{3},\\s*", "").trim();
            return ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /* ----------------------------------------------------------------- */

    /** Tìm đệ quy phần nội dung theo kiểu MIME. */
    private static String find(Map<String, Object> part, String mimeType) {
        if (mimeType.equalsIgnoreCase(String.valueOf(part.get("mimeType")))) {
            String data = decode(map(part.get("body")));
            if (data != null && !data.isBlank()) {
                return data;
            }
        }
        Object parts = part.get("parts");
        if (parts instanceof List<?> list) {
            for (Object child : list) {
                Map<String, Object> c = map(child);
                if (c != null) {
                    String found = find(c, mimeType);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        // Email một phần, không khai báo mimeType con: lấy thẳng body.
        if (part.get("parts") == null && part.get("mimeType") == null) {
            return decode(map(part.get("body")));
        }
        return null;
    }

    /** Giải mã nội dung Base64 URL. */
    private static String decode(Map<String, Object> body) {
        Object data = body == null ? null : body.get("data");
        if (data == null) {
            return null;
        }
        try {
            return new String(Base64.getUrlDecoder().decode(data.toString()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Giá trị một header, không phân biệt hoa thường. */
    private static String header(Map<String, Object> message, String name) {
        Map<String, Object> payload = map(message == null ? null : message.get("payload"));
        Object headers = payload == null ? null : payload.get("headers");
        if (headers instanceof List<?> list) {
            for (Object h : list) {
                Map<String, Object> m = map(h);
                if (m != null && name.equalsIgnoreCase(String.valueOf(m.get("name")))) {
                    Object v = m.get("value");
                    return v == null ? null : v.toString();
                }
            }
        }
        return null;
    }

    /** Ép kiểu an toàn sang Map. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }
}
