package com.familyfinance.dto;

import lombok.Data;

import java.util.List;

/** Dữ liệu đơn hàng thô từ AI; hiện không nơi nào dùng, thay bằng OrderExtractDto. */
@Data
public class OrderAIResponse {
    public String orderId;
    public String seller;
    public String orderDate;
    public String deliveredDate;
    public Long totalItemsPrice;
    public Long voucherShopee;
    public Long voucherShop;
    public Long shippingFee;
    public Long totalPayment;
    public List<Item> items;

    /** Một sản phẩm trong đơn. */
    @Data
    public static class Item {
        public String productName;
        public Integer quantity;
        public Long price;
        public String imageUrl;
    }
}