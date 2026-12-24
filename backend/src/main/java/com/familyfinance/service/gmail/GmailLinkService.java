package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.config.GoogleOAuthProperties;
import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.entity.GmailSyncSettings;
import com.familyfinance.domain.enumtype.GmailDisplayStatus;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import com.familyfinance.domain.enumtype.GmailMessageStatus;
import com.familyfinance.dto.gmail.*;
import com.familyfinance.mapper.GmailMapper;
import com.familyfinance.mapper.GmailMapper.LinkExtras;
import com.familyfinance.repository.*;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.google.GoogleApiClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 009 US1 / US3: danh sách, tổng quan, đổi nhãn, tạm dừng, hủy liên kết. Mọi truy cập theo id kiểm tra gia đình
 * đăng nhập (FR-013). DTO dựng qua {@link GmailMapper}; service chỉ tính giá trị phụ.
 */
@Service
@RequiredArgsConstructor
public class GmailLinkService {

    private final GmailAccountRepo gmailAccountRepo;
    private final GmailSyncRunRepo runRepo;
    private final GmailMessageRepo messageRepo;
    private final OrderRepo orderRepo;
    private final UserRepo userRepo;
    private final GmailSettingsService settingsService;
    private final GoogleApiClient google;
    private final GoogleOAuthProperties oauthProps;
    private final GmailSyncProperties syncProps;
    private final FamilyContext familyContext;
    private final GmailMapper mapper;

    /** Các hộp thư đã liên kết của gia đình. */
    @Transactional(readOnly = true)
    public List<GmailLinkDTO> list() {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<GmailAccount> links = gmailAccountRepo.findByFamilyIdOrderByLinkedAtAsc(familyId);
        if (links.isEmpty()) {
            return List.of();
        }
        GmailSyncSettings settings = settingsService.effective(familyId);
        Map<UUID, UserRepo.UserDisplayRef> names = userRepo.displayRefsInFamily(familyId, links.stream()
                .map(GmailAccount::getLinkedByUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<String, OrdersImportedDTO> imported = new HashMap<>();
        for (GmailMessageRepo.OrdersImportedRow r : messageRepo.countOrdersImported(familyId)) {
            imported.put(r.getMailbox(), new OrdersImportedDTO(r.getTotal(), r.getLast30Days()));
        }
        return links.stream().map(a -> toDto(a, settings, names, imported)).toList();
    }

    /** Trạng thái chung: số liên kết, cần kết nối lại, email lỗi. */
    @Transactional(readOnly = true)
    public GmailOverviewDTO overview() {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<GmailAccount> links = gmailAccountRepo.findByFamilyIdOrderByLinkedAtAsc(familyId);
        long needsReconnect = links.stream().filter(a -> a.getStatus() == GmailLinkStatus.NEEDS_RECONNECT).count();
        long persistent = links.stream().filter(a -> a.getStatus() != GmailLinkStatus.NEEDS_RECONNECT
                && a.getConsecutiveFailures() >= GmailMapper.PERSISTENT_FAILURES).count();
        long exhausted = messageRepo.countExhausted(familyId, syncProps.getMaxAutoAttempts());
        Instant lastSyncAt = links.stream().map(GmailAccount::getLastSyncFinishedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        return new GmailOverviewDTO(
                oauthProps.isConfigured(),
                links.size(),
                lastSyncAt,
                orderRepo.countByFamilyIdAndEmailIdIsNotNullAndCreatedAtAfter(familyId, LocalDateTime.now().minusDays(30)),
                messageRepo.countByFamilyIdAndStatus(familyId, GmailMessageStatus.FAILED),
                new ActionRequiredDTO(needsReconnect, persistent, exhausted, needsReconnect + persistent + exhausted));
    }

    /** Đổi nhãn và/hoặc tạm dừng (FR-007, FR-027). */
    @Transactional
    public GmailLinkDTO update(Long id, GmailLinkUpdateRequest req) {
        GmailAccount a = requireOwn(id);
        if (req.getLabel() != null) {
            String label = req.getLabel().trim();
            a.setLabel(label.isEmpty() ? null : label);
        }
        if (req.getPaused() != null) {
            a.setPaused(req.getPaused());
            Instant now = Instant.now();
            if (!req.getPaused() && (a.getNextSyncAt() == null || !a.getNextSyncAt().isAfter(now))) {
                a.setNextSyncAt(now);
            }
        }
        a = gmailAccountRepo.saveAndFlush(a);
        UUID familyId = a.getFamilyId();
        Map<UUID, UserRepo.UserDisplayRef> names = userRepo.displayRefsInFamily(familyId,
                a.getLinkedByUserId() == null ? Set.of() : Set.of(a.getLinkedByUserId()));
        Map<String, OrdersImportedDTO> imported = new HashMap<>();
        for (GmailMessageRepo.OrdersImportedRow r : messageRepo.countOrdersImported(familyId)) {
            imported.put(r.getMailbox(), new OrdersImportedDTO(r.getTotal(), r.getLast30Days()));
        }
        return toDto(a, settingsService.effective(familyId), names, imported);
    }

    /**
     * Hủy liên kết (FR-011): thu hồi quyền phía Google (nếu Google phản hồi), xóa liên kết. Email và nhật ký giữ lại
     * (link_id → NULL); đơn đã nhập không đổi; lượt đang chạy tự dừng vì mất lease.
     * Đây là chỗ DUY NHẤT xóa liên kết (SingleWritePathTest).
     */
    @Transactional
    public UnlinkResultDTO unlink(Long id) {
        GmailAccount a = requireOwn(id);
        String token = a.getRefreshToken() != null ? a.getRefreshToken() : a.getAccessToken();
        boolean revoked = google.revoke(token);
        gmailAccountRepo.delete(a);
        return new UnlinkResultDTO(revoked);
    }

    /** Liên kết phải thuộc gia đình. */
    GmailAccount requireOwn(Long id) {
        return gmailAccountRepo.findByIdAndFamilyId(id, familyContext.getCurrentFamilyId())
                .orElseThrow(() -> new BusinessException("GMAIL_LINK_NOT_FOUND", "Không tìm thấy liên kết Gmail"));
    }

    /** Liên kết kèm trạng thái đang chạy, người liên kết và số đơn đã nhập. */
    private GmailLinkDTO toDto(GmailAccount a, GmailSyncSettings settings, Map<UUID, UserRepo.UserDisplayRef> names,
                               Map<String, OrdersImportedDTO> imported) {
        boolean running = a.getCurrentRunId() != null && a.getLeaseUntil() != null
                && !a.getLeaseUntil().isBefore(Instant.now());
        GmailDisplayStatus display = GmailDisplayStatus.resolve(a.getStatus(), a.isPaused(), running);
        UserRefDTO linkedBy = UserRefDTO.of(a.getLinkedByUserId(), names);
        GmailSyncRun lastSync = runRepo.findFirstByLinkIdOrderByStartedAtDesc(a.getId()).orElse(null);
        OrdersImportedDTO orders = a.getEmail() == null ? null : imported.get(a.getEmail());
        GmailLinkDTO dto = mapper.toLinkDto(a, new LinkExtras(display, settings.isAutoSyncEnabled(), linkedBy, lastSync, orders));
        if (!running) {
            dto.setCurrentRunId(null);
        }
        return dto;
    }
}
