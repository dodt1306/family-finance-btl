package com.familyfinance.service.dashboard;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.DashboardConfig;
import com.familyfinance.domain.entity.DashboardConfigRevision;
import com.familyfinance.dto.dashboard.DashboardConfigResponse;
import com.familyfinance.dto.dashboard.DashboardConfigVersionResponse;
import com.familyfinance.dto.dashboard.DashboardRevisionItem;
import com.familyfinance.dto.dashboard.RestoreDashboardConfigRequest;
import com.familyfinance.dto.dashboard.SaveDashboardConfigRequest;
import com.familyfinance.dto.dashboard.UserRef;
import com.familyfinance.mapper.DashboardConfigMapper;
import com.familyfinance.repository.DashboardConfigRepo;
import com.familyfinance.repository.DashboardConfigRevisionRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Cấu hình dashboard chung của gia đình (FR-027–FR-033, research R7):
 * một bản / gia đình, mọi thành viên được sửa, lưu kèm baseVersion để phát hiện xung đột,
 * mỗi lần lưu thêm một phiên bản lịch sử (giữ 50 bản gần nhất).
 */
@Service
@RequiredArgsConstructor
public class DashboardConfigService {

    public static final int KEEP_REVISIONS = 50;

    private final DashboardConfigRepo configRepo;
    private final DashboardConfigRevisionRepo revisionRepo;
    private final UserRepo userRepo;
    private final DashboardConfigValidator validator;
    private final ConfigDiffSummarizer summarizer;
    private final DashboardConfigMapper mapper;
    private final FamilyContext familyContext;

    /** Cấu hình hiện tại của gia đình. */
    @Transactional(readOnly = true)
    public DashboardConfigResponse get() {
        return current(familyContext.getCurrentFamilyId());
    }

    /** Phiên bản hiện tại và người sửa cuối. */
    @Transactional(readOnly = true)
    public DashboardConfigVersionResponse version() {
        UUID familyId = familyContext.getCurrentFamilyId();
        return configRepo.findById(familyId)
                .map(c -> mapper.toVersion(c, userRef(c.getUpdatedBy())))
                .orElseGet(DashboardConfigVersionResponse::new);
    }

    /** Lưu cấu hình mới. */
    @Transactional
    public DashboardConfigResponse save(SaveDashboardConfigRequest req) {
        String action = req.getAction() == null ? "SAVE" : req.getAction();
        return write(req.getBaseVersion(), req.getContent(), action, null);
    }

    /** Lưu lại nội dung của một phiên bản cũ thành phiên bản mới. */
    @Transactional
    public DashboardConfigResponse restore(RestoreDashboardConfigRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        DashboardConfigRevision rev = revisionRepo.findByFamilyIdAndVersion(familyId, req.getVersion())
                .orElseThrow(() -> notFound(req.getVersion()));
        return write(req.getBaseVersion(), rev.getContent(), "RESTORE", rev.getVersion());
    }

    /** Các phiên bản gần nhất. */
    @Transactional(readOnly = true)
    public List<DashboardRevisionItem> revisions(int limit) {
        UUID familyId = familyContext.getCurrentFamilyId();
        int n = Math.max(1, Math.min(limit, KEEP_REVISIONS));
        return revisionRepo.latest(familyId, n).stream()
                .map(r -> mapper.toItem(r, userRef(r.getCreatedBy())))
                .toList();
    }

    /** Một phiên bản kèm nội dung. */
    @Transactional(readOnly = true)
    public DashboardRevisionItem revision(int version) {
        UUID familyId = familyContext.getCurrentFamilyId();
        DashboardConfigRevision r = revisionRepo.findByFamilyIdAndVersion(familyId, version)
                .orElseThrow(() -> notFound(version));
        return mapper.toDetail(r, userRef(r.getCreatedBy()));
    }

    /* ======================= Nội bộ ======================= */

    /** Kiểm tra, ghi cấu hình theo phiên bản gốc và thêm vào lịch sử. */
    private DashboardConfigResponse write(int baseVersion, JsonNode content, String action, Integer restoredFrom) {
        UUID familyId = familyContext.getCurrentFamilyId();
        UUID userId = familyContext.getCurrentUserId();
        validator.validate(content);
        String json = content.toString();

        DashboardConfig before = configRepo.findById(familyId).orElse(null);
        JsonNode beforeContent = before != null ? before.getContent() : null;

        int changed = baseVersion == 0
                ? configRepo.insertIfAbsent(familyId, json, userId)
                : configRepo.updateIfVersion(familyId, baseVersion, json, userId);
        if (changed == 0) {
            throw new BusinessException("DASHBOARD_CONFIG_CONFLICT",
                    "Cấu hình đã được thành viên khác lưu sau khi bạn bắt đầu chỉnh", current(familyId));
        }
        int newVersion = baseVersion + 1;
        String summary = switch (action) {
            case "RESTORE" -> "Khôi phục phiên bản " + restoredFrom + " · " + summarizer.summarize(beforeContent, content);
            case "RESET_DEFAULT" -> "Khôi phục cấu hình mặc định";
            default -> summarizer.summarize(beforeContent, content);
        };
        revisionRepo.append(familyId, newVersion, json, summary, action, restoredFrom, userId);
        revisionRepo.pruneKeep(familyId, KEEP_REVISIONS);
        return current(familyId);
    }

    /** Cấu hình theo gia đình, rỗng nếu chưa lưu lần nào. */
    private DashboardConfigResponse current(UUID familyId) {
        return configRepo.findById(familyId)
                .map(c -> mapper.toResponse(c, userRef(c.getUpdatedBy())))
                .orElseGet(DashboardConfigResponse::new);
    }

    /** Tên người dùng, đánh dấu nếu đã rời gia đình. */
    private UserRef userRef(UUID userId) {
        if (userId == null) return null;
        UUID familyId = familyContext.getCurrentFamilyId();
        return userRepo.findById(userId)
                .map(u -> new UserRef(userId, u.effectiveName(),
                        u.getFamily() != null && familyId.equals(u.getFamily().getId()) ? null : Boolean.TRUE))
                .orElse(new UserRef(userId, null, Boolean.TRUE));
    }

    /** Lỗi phiên bản không có trong lịch sử. */
    private static BusinessException notFound(int version) {
        return new BusinessException("DASHBOARD_REVISION_NOT_FOUND", "Không có phiên bản " + version + " trong lịch sử");
    }
}
