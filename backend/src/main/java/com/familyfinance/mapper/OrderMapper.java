package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Order;
import com.familyfinance.dto.OrderDTO;
import org.mapstruct.*;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring", uses = OrderItemMapper.class)
public interface OrderMapper {

    /**
     * Không bao giờ gắn khoản nợ khi dựng entity từ DTO: gắn / gỡ chỉ qua LiabilityService để có
     * biến động nợ (spec 003 FR-008, FR-016; T044).
     */
    @Mapping(target = "liability", ignore = true)
    Order toEntity(OrderDTO dto);

    /** Entity sang DTO; tình trạng thanh toán và khóa do OrderService gán. */
    @Mapping(target = "liabilitiesId", source = "liability.id")
    @Mapping(target = "liabilityName", source = "liability.name")
    @Mapping(target = "settledAmount", ignore = true)
    @Mapping(target = "locked", ignore = true)
    @Mapping(target = "lockedMonth", ignore = true)
    OrderDTO toDTO(Order entity);

    // 🔥 set quan hệ 2 chiều
    @AfterMapping
    default void linkItems(@MappingTarget Order order) {
        if (order.getItems() != null) {
            order.getItems().forEach(i -> i.setOrder(order));
        }
    }
}