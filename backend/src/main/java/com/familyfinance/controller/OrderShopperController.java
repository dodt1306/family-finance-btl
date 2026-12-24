package com.familyfinance.controller;


import com.familyfinance.dto.OrderDTO;
import com.familyfinance.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** API đơn hàng Shopee. */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderShopperController {

    private final OrderService orderService;

    /** Tạo hoặc lưu một đơn hàng. */
    @PostMapping
    public OrderDTO create(@RequestBody OrderDTO dto) {
        return orderService.create(dto);
    }

    /** Xem một đơn theo mã đơn. */
    @GetMapping("/{orderId}")
    public OrderDTO get(@PathVariable String orderId) {
        return orderService.getByOrderId(orderId);
    }

    /** Danh sách đơn hàng của gia đình. */
    @GetMapping
    public List<OrderDTO> getAll() {
        return orderService.getAll();
    }

    /** Xóa một đơn hàng. */
    @DeleteMapping("/{orderId}")
    public void delete(@PathVariable String orderId) {
        orderService.delete(orderId);
    }
}