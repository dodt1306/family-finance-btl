package com.familyfinance.mapper;

import com.familyfinance.domain.entity.OrderItem;
import com.familyfinance.dto.OrderItemDto;
import org.mapstruct.Mapper;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface OrderItemMapper {

    /** DTO sang entity. */
    OrderItem toEntity(OrderItemDto dto);

    /** Entity sang DTO. */
    OrderItemDto toDTO(OrderItem entity);
}