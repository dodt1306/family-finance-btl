package com.familyfinance.domain.entity;


import jakarta.persistence.*;
import lombok.*;

/** Một sản phẩm trong đơn hàng (bảng order_items). */
@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // 🔥 FK
    @ManyToOne
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(name = "product_name")
    private String productName;

    private Integer quantity;

    private Long price;

    @Column(name = "image_url")
    private String imageUrl;
}
