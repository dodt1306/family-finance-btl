package com.familyfinance.dto;

import lombok.Data;

/** Một sản phẩm trong đơn hàng. */
@Data
public class OrderItemDto {
    private String productName;
    private Integer quantity;
    private Long price;
    private String imageUrl;
}