package com.familyfinance.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình Gemini (google.ai): API key và tên model. */
@ConfigurationProperties(prefix = "google.ai")
@Data
public class GeminiProperties {
    private String apiKey;
    private String model = "gemini-2.5-flash";
}