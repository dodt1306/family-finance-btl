package com.familyfinance.repository;

import com.familyfinance.domain.entity.AutoConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng auto_configs. */
public interface AutoConfigRepo extends JpaRepository<AutoConfig, UUID> {

    /** Cấu hình theo loại của gia đình. */
    Optional<AutoConfig> findByFamilyIdAndType(UUID familyId, String type);

    /** Các cấu hình, mới sửa trước. */
    List<AutoConfig> findByFamilyIdOrderByUpdatedAtDesc(UUID familyId);

    /** Cấu hình đang bật được sửa gần nhất. */
    Optional<AutoConfig> findFirstByFamilyIdAndEnabledTrueOrderByUpdatedAtDesc(UUID familyId);
}