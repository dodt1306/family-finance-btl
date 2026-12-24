package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GoogleOAuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * 009 research R2a: địa chỉ ứng dụng để quay về sau khi đồng ý trên Google. Chuẩn hóa thành
 * {@code scheme://host[:port]} và so khớp chính xác với danh sách cho phép (chặn chuyển hướng tùy ý).
 */
@Component
@RequiredArgsConstructor
public class ReturnOriginPolicy {

    private final GoogleOAuthProperties props;

    /** Chuẩn hóa; sai định dạng / scheme lạ / có userinfo → rỗng. */
    public static Optional<String> normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return Optional.empty();
        }
        if (uri.getRawUserInfo() != null || uri.getHost() == null || uri.getHost().isBlank()) {
            return Optional.empty();
        }
        int port = uri.getPort();
        boolean defaultPort = port == -1 || ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return Optional.of(scheme + "://" + host + (defaultPort ? "" : ":" + port));
    }

    /** Địa chỉ đã chuẩn hóa nếu được phép; ngược lại ném GMAIL_RETURN_ORIGIN_NOT_ALLOWED. */
    public String requireAllowed(String raw) {
        Optional<String> origin = normalize(raw);
        if (origin.isPresent() && allowed().contains(origin.get())) {
            return origin.get();
        }
        throw new BusinessException("GMAIL_RETURN_ORIGIN_NOT_ALLOWED", "Địa chỉ ứng dụng không được phép liên kết Gmail");
    }

    /** Địa chỉ quay về khi không đọc được phiên liên kết. */
    /** 010 research R11: địa chỉ ứng dụng cho liên kết đặt lại mật khẩu; ngoài danh sách cho phép → fallback(). */
    public String resolveOrFallback(String raw) {
        Optional<String> origin = normalize(raw);
        return origin.isPresent() && allowed().contains(origin.get()) ? origin.get() : fallback();
    }

    /** Địa chỉ quay về mặc định. */
    public String fallback() {
        return normalize(props.getDefaultReturnOrigin())
                .or(() -> allowed().stream().findFirst())
                .orElse("");
    }

    /** Các địa chỉ được phép, đã chuẩn hóa. */
    private List<String> allowed() {
        return props.getAllowedReturnOrigins() == null ? List.of() : props.getAllowedReturnOrigins().stream()
                .map(ReturnOriginPolicy::normalize)
                .flatMap(Optional::stream)
                .filter(Objects::nonNull)
                .toList();
    }
}
