package com.familyfinance.dto;


import jakarta.persistence.JoinColumn;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Đơn hàng trả về cho giao diện, kèm khoản nợ đang gắn và tình trạng khóa. */
@Data
public class OrderDTO {
    private Integer id;
    private UUID familyId;
    private String orderId;
    private String seller;
    private LocalDateTime orderDate;
    private LocalDate deliveredDate;

    private Long totalItemsPrice;
    private Long voucherShopee;
    private Long voucherShop;
    private Long shippingFee;
    private Long totalPayment;

    private String emailId;
    private UUID liabilitiesId;

    /* Spec 006 — giá trị suy ra, chỉ đọc (contracts/api.md mục B). Null / false khi đơn chưa gắn. */
    private String liabilityName;
    private Long settledAmount;
    private Boolean locked;
    private String lockedMonth;

    private List<OrderItemDto> items;
}