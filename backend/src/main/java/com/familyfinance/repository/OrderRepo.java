package com.familyfinance.repository;

import com.familyfinance.domain.entity.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng orders. */
public interface OrderRepo extends JpaRepository<Order, Integer> {
    /** Mã đơn đã tồn tại chưa. */
    boolean existsByOrderId(String orderId);
    /** Email đã được nhập thành đơn chưa. */
    boolean existsByEmailId(String emailId);
    /** Đơn theo mã đơn. */
    Order findByOrderId(String orderId);
    /** Xóa đơn theo mã đơn. */
    void deleteByOrderId(String orderId);

    /** Đơn của một gia đình (spec 003 FR-012). */
    List<Order> findByFamilyId(UUID familyId, Sort sort);

    /** Đơn theo mã, chỉ khi thuộc gia đình. */
    Optional<Order> findByOrderIdAndFamilyId(String orderId, UUID familyId);

    /* ---------- 009: chống trùng khi nhập đơn từ email (research R8) ---------- */
    Optional<Order> findFirstByFamilyIdAndEmailId(UUID familyId, String emailId);

    /** Một đơn theo mã trong gia đình. */
    Optional<Order> findFirstByFamilyIdAndOrderId(UUID familyId, String orderId);

    /** Số đơn nhập từ email sau một thời điểm. */
    long countByFamilyIdAndEmailIdIsNotNullAndCreatedAtAfter(UUID familyId, java.time.LocalDateTime after);

    /** Các đơn theo danh sách mã. */
    List<Order> findByIdIn(java.util.Collection<Integer> ids);
}
