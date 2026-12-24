package com.familyfinance.repository;

import com.familyfinance.domain.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;

/** Truy vấn bảng order_items. */
public interface OrderItemRepo extends JpaRepository<OrderItem, Integer> {
}