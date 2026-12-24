package com.familyfinance.service.gmail;

import com.familyfinance.domain.entity.GmailSyncSettings;
import com.familyfinance.dto.gmail.GmailSyncSettingsDTO;
import com.familyfinance.dto.gmail.GmailSyncSettingsRequest;
import com.familyfinance.dto.gmail.UserRefDTO;
import com.familyfinance.mapper.GmailMapper;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailSyncSettingsRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 009 FR-026–FR-028: thiết lập đồng bộ của gia đình. Chưa lưu thì dùng mặc định (bật, 15 phút, 30 ngày). */
@Service
@RequiredArgsConstructor
public class GmailSettingsService {

    private final GmailSyncSettingsRepo settingsRepo;
    private final GmailAccountRepo gmailAccountRepo;
    private final UserRepo userRepo;
    private final FamilyContext familyContext;
    private final GmailMapper mapper;

    /** Thiết lập hiệu lực; không tạo dòng khi chưa có. */
    @Transactional(readOnly = true)
    public GmailSyncSettings effective(UUID familyId) {
        return settingsRepo.findById(familyId).orElseGet(() -> GmailSyncSettings.defaults(familyId));
    }

    /** Cài đặt đồng bộ của gia đình. */
    @Transactional(readOnly = true)
    public GmailSyncSettingsDTO get() {
        UUID familyId = familyContext.getCurrentFamilyId();
        GmailSyncSettings s = effective(familyId);
        return mapper.toSettingsDto(s, userRef(familyId, s.getUpdatedByUserId()));
    }

    /** Lưu và tính lại lượt kế tiếp của mọi liên kết trong gia đình theo chu kỳ mới (FR-028). */
    @Transactional
    public GmailSyncSettingsDTO update(GmailSyncSettingsRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        UUID userId = familyContext.getCurrentUserId();
        GmailSyncSettings s = settingsRepo.findById(familyId).orElseGet(() -> GmailSyncSettings.defaults(familyId));
        s.setAutoSyncEnabled(req.getAutoSyncEnabled());
        s.setIntervalMinutes(req.getIntervalMinutes());
        s.setInitialLookbackDays(req.getInitialLookbackDays());
        s.setUpdatedByUserId(userId);
        s.setUpdatedAt(Instant.now());
        s = settingsRepo.save(s);
        gmailAccountRepo.rescheduleFamily(familyId, s.getIntervalMinutes());
        return mapper.toSettingsDto(s, userRef(familyId, userId));
    }

    /** Tên người cập nhật cuối. */
    private UserRefDTO userRef(UUID familyId, UUID userId) {
        if (userId == null) {
            return null;
        }
        return UserRefDTO.of(userId, userRepo.displayRefsInFamily(familyId, List.of(userId)));
    }
}
