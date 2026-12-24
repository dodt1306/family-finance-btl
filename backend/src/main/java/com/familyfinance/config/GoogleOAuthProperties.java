package com.familyfinance.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 009 research R2, R2a: cấu hình OAuth Google. Giá trị thật chỉ đặt bằng biến môi trường
 * ({@code GOOGLE_OAUTH_*}), không ghi vào mã nguồn (FR-016).
 */
@ConfigurationProperties(prefix = "google.oauth")
@Data
public class GoogleOAuthProperties {

    private String clientId;
    private String clientSecret;
    private String redirectUri;

    /** Các địa chỉ ứng dụng được phép quay về sau khi đồng ý trên Google (scheme://host[:port]). */
    private List<String> allowedReturnOrigins = new ArrayList<>();

    /** Địa chỉ quay về khi không đọc được phiên liên kết (state sai / hết hạn, chưa cấu hình). */
    private String defaultReturnOrigin;

    /** Đã có đủ client id và client secret chưa. */
    public boolean isConfigured() {
        return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }
}
