package com.familyfinance.domain.entity;


import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Đơn hàng Shopee đọc từ email (bảng orders). */
@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "family_id")
    private UUID familyId;

    @Column(name = "order_id")
    private String orderId;

    private String seller;

    @Column(name = "order_date")
    private LocalDateTime orderDate;

    @Column(name = "delivered_date")
    private LocalDate deliveredDate;

    @Column(name = "total_items_price")
    private Long totalItemsPrice;

    @Column(name = "voucher_shopee")
    private Long voucherShopee;

    @Column(name = "voucher_shop")
    private Long voucherShop;

    @Column(name = "shipping_fee")
    private Long shippingFee;

    @Column(name = "total_payment")
    private Long totalPayment;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "email_id")
    private String emailId;

    @Column(name = "transaction_id")
    private UUID transactionId;

    @ManyToOne
    @JoinColumn(name = "liabilities_id")
    private Liability liability;


    // 🔥 relation
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    private List<OrderItem> items;
}