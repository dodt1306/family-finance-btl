package com.familyfinance.service;

import com.familyfinance.config.GeminiProperties;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.dto.OrderExtractDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Gọi API Gemini của Google để đọc thông tin đơn hàng từ nội dung email. */
@Service
public class GeminiService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;

    /** Tạo HTTP client tới generativelanguage.googleapis.com, gửi API key qua header x-goog-api-key. */
    public GeminiService(RestClient.Builder builder,
                         GeminiProperties properties,
                         ObjectMapper objectMapper) {

        this.restClient = builder
                .baseUrl("https://generativelanguage.googleapis.com")
                .defaultHeader("x-goog-api-key", properties.getApiKey())
                .build();

        this.objectMapper = objectMapper;
        this.model = "gemini-2.5-flash"; // 🔥 FIX cứng luôn
    }

    /**
     * Đọc thông tin đơn hàng từ nội dung email. 009 research R9: lỗi được phân loại qua {@link GeminiException}
     * (AI_RATE_LIMITED không tính vào số lần thử của email).
     */
    public OrderExtractDto extract(String rawText) {

        String requestJson = buildRequestJson(rawText);

        String responseBody;
        try {
            responseBody = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model) // ✅ đúng v1beta
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestJson)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new GeminiException(GmailReasonCode.AI_RATE_LIMITED, "HTTP 429", e);
        } catch (HttpServerErrorException | ResourceAccessException e) {
            throw new GeminiException(GmailReasonCode.AI_UNAVAILABLE, e.getClass().getSimpleName(), e);
        } catch (HttpClientErrorException e) {
            throw new GeminiException(GmailReasonCode.EXTRACT_FAILED, "HTTP " + e.getStatusCode().value(), e);
        }

        try {
            String json = extractText(responseBody);
            OrderExtractDto dto = objectMapper.readValue(json, OrderExtractDto.class);

            if (dto.getCreatedAt() == null) {
                dto.setCreatedAt(LocalDateTime.now());
            }

            return dto;

        } catch (Exception e) {
            throw new GeminiException(GmailReasonCode.EXTRACT_FAILED, "không đọc được JSON", e);
        }
    }

    // 🔥 PROMPT CHUẨN CHO TEXT (KHÔNG PHẢI HTML)
    private String buildRequestJson(String text) {

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseJsonSchema", buildSchema());
        generationConfig.put("temperature", 0.0);

        Map<String, Object> part = Map.of(
                "text", """
                Extract order data from RAW TEXT.

                Rules:
                - Input is NOT HTML, it's cleaned text
                - Extract correct values even if text is messy
                - Fix corrupted numbers (e.g. 119900214 → 19900)
                - Date MUST be ISO format yyyy-MM-dd'T'HH:mm:ss
                - Convert any date format to ISO
                - Prices must be integer
                - Ignore duplicated text
                - Return ONLY JSON

                TEXT:
                """ + text
        );

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(part))),
                "generationConfig", generationConfig
        );

        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Lấy phần văn bản trả lời trong candidates[0].content.parts[0].text. */
    private String extractText(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            return root.path("candidates")
                    .path(0)
                    .path("content")
                    .path("parts")
                    .path(0)
                    .path("text")
                    .asText();
        } catch (Exception e) {
            throw new RuntimeException("Cannot parse Gemini response: " + responseBody);
        }
    }

    // 🔥 schema giữ nguyên (OK rồi)
    private Map<String, Object> buildSchema() {

        Map<String, Object> item = Map.of(
                "type", "object",
                "properties", Map.of(
                        "productName", Map.of("type", "string"),
                        "quantity", Map.of("type", "integer"),
                        "price", Map.of("type", "integer"),
                        "imageUrl", Map.of("type", List.of("string", "null"))
                ),
                "required", List.of("productName", "quantity", "price")
        );

        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "orderId", Map.of("type", "string"),
                        "seller", Map.of("type", List.of("string", "null")),
                        "orderDate", Map.of("type", List.of("string", "null")),
                        "deliveredDate", Map.of("type", List.of("string", "null")),
                        "totalItemsPrice", Map.of("type", List.of("integer", "null")),
                        "voucherShopee", Map.of("type", List.of("integer", "null")),
                        "voucherShop", Map.of("type", List.of("integer", "null")),
                        "shippingFee", Map.of("type", List.of("integer", "null")),
                        "totalPayment", Map.of("type", List.of("integer", "null")),
                        "items", Map.of("type", "array", "items", item)
                ),
                "required", List.of("orderId", "items")
        );
    }
}
