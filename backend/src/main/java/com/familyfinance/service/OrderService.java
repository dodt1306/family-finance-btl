package com.familyfinance.service;


import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Order;
import com.familyfinance.dto.OrderDTO;
import com.familyfinance.dto.OrderSettlement;
import com.familyfinance.mapper.OrderMapper;
import com.familyfinance.repository.OrderRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Đơn hàng mua trả sau. Chỉ dữ liệu của gia đình đăng nhập (spec 003 FR-012).
 * Tạo đơn KHÔNG gắn khoản nợ: gắn / gỡ chỉ qua LiabilityService (biến động nợ, FR-008, FR-016).
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepo orderRepository;

    private final OrderMapper orderMapper;

    private final FamilyContext familyContext;

    private final OrderSettlementService orderSettlementService;

    /** Luôn tạo đơn mới (bỏ qua id client gửi), thuộc gia đình đăng nhập, chưa gắn khoản nợ (T044). */
    @Transactional
    public OrderDTO create(OrderDTO dto) {
        UUID familyId = familyContext.getCurrentFamilyId();
        if (dto.getFamilyId() != null && !dto.getFamilyId().equals(familyId)) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Đơn hàng không thuộc gia đình hiện tại");
        }

        Order order = orderMapper.toEntity(dto);
        order.setId(null);
        order.setFamilyId(familyId);
        order.setLiability(null);
        order.setCreatedAt(LocalDateTime.now());

        Order saved = orderRepository.save(order);

        return orderMapper.toDTO(saved);
    }

    /** Đơn hàng theo mã, thuộc gia đình hiện tại. */
    @Transactional(readOnly = true)
    public OrderDTO getByOrderId(String orderId) {
        return orderMapper.toDTO(requireOwnOrder(orderId));
    }

    /** Kèm trạng thái khóa / số đã trả của đơn đang gắn khoản nợ (spec 006 FR-005, contracts mục B). */
    @Transactional(readOnly = true)
    public List<OrderDTO> getAll() {
        UUID familyId = familyContext.getCurrentFamilyId();
        Map<Integer, OrderSettlement> settlements = orderSettlementService.forFamily(familyId);
        return orderRepository.findByFamilyId(familyId, Sort.by(Sort.Direction.DESC, "orderDate"))
                .stream()
                .map(order -> {
                    OrderDTO dto = orderMapper.toDTO(order);
                    OrderSettlement s = order.getLiability() != null ? settlements.get(order.getId()) : null;
                    dto.setLocked(s != null && s.locked());
                    dto.setSettledAmount(s != null ? s.settledAmount() : null);
                    dto.setLockedMonth(s != null ? s.lockedMonth() : null);
                    return dto;
                })
                .toList();
    }

    /**
     * Đơn đang gắn khoản nợ không được xóa: biến động "gắn đơn" của khoản nợ sẽ mất nguồn
     * (spec 003, research R12). Gỡ đơn khỏi khoản nợ trước.
     */
    @Transactional
    public void delete(String orderId) {
        Order order = requireOwnOrder(orderId);
        if (order.getLiability() != null) {
            throw new BusinessException("ORDER_ATTACHED", "Hãy gỡ đơn khỏi khoản nợ trước khi xóa");
        }
        orderRepository.delete(order);
    }

    /** Đơn phải tồn tại và thuộc gia đình. */
    private Order requireOwnOrder(String orderId) {
        return orderRepository.findByOrderIdAndFamilyId(orderId, familyContext.getCurrentFamilyId())
                .orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng " + orderId));
    }
}
