package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.AutoConfig;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.domain.enumtype.LiabilityStatus;
import com.familyfinance.dto.AutoConfigRequest;
import com.familyfinance.dto.AutoConfigResponse;
import com.familyfinance.mapper.AutoConfigMapper;
import com.familyfinance.repository.AutoConfigRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Quản lý cấu hình tự gắn đơn hàng từ Gmail vào khoản nợ. */
@Service
@RequiredArgsConstructor
public class AutoConfigService {

    private final AutoConfigRepo autoConfigRepo;
    private final LiabilityService liabilityService;
    private final LiabilityRepo liabilityRepo;
    private final FamilyContext familyContext;
    private final AutoConfigMapper autoConfigMapper;

    /** 009: familyId tùy chọn — null = gia đình đăng nhập. */
    @Transactional(readOnly = true)
    public List<AutoConfigResponse> listByFamilyId(UUID requestedFamilyId) {
        UUID familyId = currentFamily(requestedFamilyId);
        return autoConfigRepo.findByFamilyIdOrderByUpdatedAtDesc(familyId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /** Tạo hoặc cập nhật cấu hình; khoản nợ đích phải thuộc gia đình và đang hoạt động. */
    @Transactional
    public AutoConfigResponse upsert(AutoConfigRequest req) {
        // Gia đình lấy từ phiên đăng nhập; khoản nợ phải thuộc gia đình đó (spec 003 FR-012, T046).
        UUID familyId = currentFamily(req.getFamilyId());
        if (req.getLiabilityId() == null) {
            throw new IllegalArgumentException("liabilityId is required");
        }

        Liability liability = liabilityService.requireOwnLiability(req.getLiabilityId());

        String type = normalizeType(req.getType());
        boolean enabled = req.getEnabled() == null || req.getEnabled();
        if (enabled) {
            requireActive(liability);
        }

        AutoConfig config = autoConfigRepo.findByFamilyIdAndType(familyId, type)
                .orElseGet(AutoConfig::new);

        config.setFamilyId(familyId);
        config.setLiabilityId(liability.getId());
        config.setType(type);
        config.setEnabled(enabled);

        return toResponse(autoConfigRepo.save(config));
    }

    /** Bật / tắt; chỉ bật được khi khoản nợ đích còn hoạt động. */
    @Transactional
    public AutoConfigResponse toggle(UUID id, boolean enabled) {
        AutoConfig config = requireOwnConfig(id);
        if (enabled) {
            requireActive(liabilityRepo.findById(config.getLiabilityId()).orElse(null));
        }

        config.setEnabled(enabled);
        return toResponse(autoConfigRepo.save(config));
    }

    /** Xóa cấu hình của gia đình. */
    @Transactional
    public void delete(UUID id) {
        autoConfigRepo.delete(requireOwnConfig(id));
    }

    /** Khoản nợ đích của quy tắc đang bật; null khi tắt hoặc khoản nợ không còn hoạt động (009 FR-031). */
    @Transactional(readOnly = true)
    public UUID resolveLiabilityIdForOrder(UUID familyId, String type) {
        String normalizedType = normalizeType(type);

        return autoConfigRepo.findByFamilyIdAndType(familyId, normalizedType)
                .filter(AutoConfig::getEnabled)
                .map(AutoConfig::getLiabilityId)
                .filter(id -> liabilityRepo.findById(id).map(l -> l.getStatus() == LiabilityStatus.ACTIVE).orElse(false))
                .orElse(null);
    }

    /** familyId từ request (giữ tương thích, tùy chọn) phải khớp gia đình đăng nhập. */
    private UUID currentFamily(UUID requested) {
        UUID current = familyContext.getCurrentFamilyId();
        if (requested != null && !requested.equals(current)) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Không có quyền với cấu hình của gia đình khác");
        }
        return current;
    }

    /** Cấu hình thuộc gia đình hiện tại. */
    private AutoConfig requireOwnConfig(UUID id) {
        AutoConfig config = autoConfigRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("AutoConfig not found"));
        currentFamily(config.getFamilyId());
        return config;
    }

    /** Báo lỗi nếu khoản nợ đích không còn hoạt động. */
    private static void requireActive(Liability liability) {
        if (liability == null || liability.getStatus() != LiabilityStatus.ACTIVE) {
            throw new BusinessException("AUTO_CONFIG_LIABILITY_INACTIVE",
                    "Khoản nợ đích không còn hoạt động, hãy chọn khoản khác");
        }
    }

    /** Chuẩn hóa loại cấu hình, để trống thì là DEFAULT. */
    private String normalizeType(String type) {
        return (type == null || type.isBlank()) ? "DEFAULT" : type.trim().toUpperCase();
    }

    /** Cấu hình kèm thông tin khoản nợ đích. */
    private AutoConfigResponse toResponse(AutoConfig config) {
        Liability liability = config.getLiabilityId() == null ? null
                : liabilityRepo.findById(config.getLiabilityId()).orElse(null);
        return autoConfigMapper.toResponse(config, liability);
    }
}
