package com.familyfinance.repository;

import com.familyfinance.domain.entity.SavingsDetail;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Truy vấn bảng savings_details. */
public interface SavingsDetailRepo extends JpaRepository<SavingsDetail, UUID> {

    /** Thông tin mọi sổ tiết kiệm của gia đình. */
    List<SavingsDetail> findByFamilyId(UUID familyId);
}
