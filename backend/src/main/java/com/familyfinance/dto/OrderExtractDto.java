package com.familyfinance.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
/** Thông tin đơn hàng Gemini đọc được từ email. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Data
public class OrderExtractDto {

    private UUID familyId; // set từ bên ngoài, không lấy từ HTML
    private String orderId;
    private String seller;
    private LocalDateTime orderDate;
    private LocalDate deliveredDate;
    private Long totalItemsPrice;
    private Long voucherShopee;
    private Long voucherShop;
    private Long shippingFee;
    private Long totalPayment;
    private LocalDateTime createdAt;
    private List<OrderItemDto> items;
}