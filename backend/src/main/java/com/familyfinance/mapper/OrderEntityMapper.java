package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Order;
import com.familyfinance.domain.entity.OrderItem;
import com.familyfinance.dto.OrderExtractDto;
import com.familyfinance.dto.OrderItemDto;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Chuyển đổi giữa đơn hàng AI đọc được và entity Order (viết tay để đặt giá trị mặc định). */
@Component
public class OrderEntityMapper {
    /** Dựng entity từ dữ liệu AI, thiếu số thì ghi 0. */
    public Order toEntity(OrderExtractDto dto, UUID familyId) {
        Order order = new Order();

        order.setFamilyId(familyId);
        order.setOrderId(dto.getOrderId());
        order.setSeller(dto.getSeller());
        order.setOrderDate(dto.getOrderDate());
        order.setDeliveredDate(dto.getDeliveredDate());
        order.setTotalItemsPrice(defaultLong(dto.getTotalItemsPrice()));
        order.setVoucherShopee(defaultLong(dto.getVoucherShopee()));
        order.setVoucherShop(defaultLong(dto.getVoucherShop()));
        order.setShippingFee(defaultLong(dto.getShippingFee()));
        order.setTotalPayment(defaultLong(dto.getTotalPayment()));
        order.setCreatedAt(dto.getCreatedAt() != null ? dto.getCreatedAt() : LocalDateTime.now());

        List<OrderItem> items = new ArrayList<>();
        if (dto.getItems() != null) {
            for (OrderItemDto itemDto : dto.getItems()) {
                OrderItem item = new OrderItem();
                item.setProductName(itemDto.getProductName());
                item.setQuantity(defaultInt(itemDto.getQuantity()));
                item.setPrice(defaultLong(itemDto.getPrice()));
                item.setImageUrl(itemDto.getImageUrl());
                item.setOrder(order);
                items.add(item);
            }
        }

        order.setItems(items);
        return order;
    }

    /** Dựng DTO từ entity. */
    public OrderExtractDto toDto(Order order) {
        OrderExtractDto dto = new OrderExtractDto();
        dto.setFamilyId(order.getFamilyId());
        dto.setOrderId(order.getOrderId());
        dto.setSeller(order.getSeller());
        dto.setOrderDate(order.getOrderDate());
        dto.setDeliveredDate(order.getDeliveredDate());
        dto.setTotalItemsPrice(order.getTotalItemsPrice());
        dto.setVoucherShopee(order.getVoucherShopee());
        dto.setVoucherShop(order.getVoucherShop());
        dto.setShippingFee(order.getShippingFee());
        dto.setTotalPayment(order.getTotalPayment());
        dto.setCreatedAt(order.getCreatedAt());

        if (order.getItems() != null) {
            List<OrderItemDto> items = new ArrayList<>();
            for (OrderItem item : order.getItems()) {
                OrderItemDto i = new OrderItemDto();
                i.setProductName(item.getProductName());
                i.setQuantity(item.getQuantity());
                i.setPrice(item.getPrice());
                i.setImageUrl(item.getImageUrl());
                items.add(i);
            }
            dto.setItems(items);
        }

        return dto;
    }

    /** Null thành 0. */
    private Long defaultLong(Long value) {
        return value == null ? 0L : value;
    }

    /** Null thành 0. */
    private Integer defaultInt(Integer value) {
        return value == null ? 0 : value;
    }
}