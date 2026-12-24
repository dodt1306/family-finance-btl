package com.familyfinance.mapper;

import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.entity.GmailSyncRunItem;
import com.familyfinance.domain.entity.GmailSyncSettings;
import com.familyfinance.domain.enumtype.GmailDisplayStatus;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import com.familyfinance.domain.enumtype.GmailReasonCode;
import com.familyfinance.dto.gmail.*;
import org.mapstruct.AfterMapping;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.time.Duration;
import java.util.List;

/**
 * 009 research R21 (Nguyên tắc IV): mọi DTO Gmail trả ra controller đều dựng ở đây. Service chỉ tính giá trị phụ
 * (trạng thái hiển thị, người thực hiện, số đơn, ...) và truyền vào qua {@code @Context}.
 * Token / code_verifier không có trong DTO nào (FR-015).
 */
@Mapper(componentModel = "spring")
public interface GmailMapper {

    /** Số lỗi tạm thời liên tiếp để coi là cần chú ý (FR-003). */
    int PERSISTENT_FAILURES = 5;

    /** Giá trị phụ của một thẻ Gmail do service tính. */
    record LinkExtras(GmailDisplayStatus displayStatus, boolean autoSyncEnabled, UserRefDTO linkedBy,
                      GmailSyncRun lastSync, OrdersImportedDTO ordersImported) {
    }

    /* ----------------------------- Liên kết ----------------------------- */

    /** Liên kết Gmail cho giao diện. */
    @Mapping(target = "linkedBy", ignore = true)
    @Mapping(target = "relinked", ignore = true)
    @Mapping(target = "displayStatus", ignore = true)
    @Mapping(target = "displayLabel", ignore = true)
    @Mapping(target = "attention", ignore = true)
    @Mapping(target = "autoSyncEnabled", ignore = true)
    @Mapping(target = "lastSync", ignore = true)
    @Mapping(target = "nextSyncAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "ordersImported", ignore = true)
    GmailLinkDTO toLinkDto(GmailAccount account, @Context LinkExtras extras);

    /** Gán trạng thái hiển thị, người liên kết và số đơn đã nhập. */
    @AfterMapping
    default void fillLink(GmailAccount a, @MappingTarget GmailLinkDTO dto, @Context LinkExtras x) {
        dto.setLinkedBy(x.linkedBy());
        dto.setRelinked(a.getRelinkCount() > 0);
        dto.setDisplayStatus(x.displayStatus());
        dto.setDisplayLabel(x.displayStatus().label);
        dto.setAttention(a.getStatus() == GmailLinkStatus.NEEDS_RECONNECT
                || a.getConsecutiveFailures() >= PERSISTENT_FAILURES);
        dto.setAutoSyncEnabled(x.autoSyncEnabled());
        dto.setLastSync(toLastSync(x.lastSync()));
        boolean noNext = a.isPaused() || !x.autoSyncEnabled() || a.getStatus() == GmailLinkStatus.NEEDS_RECONNECT;
        dto.setNextSyncAt(noNext ? null : a.getNextSyncAt());
        GmailReasonCode err = GmailReasonCode.parse(a.getLastErrorCode());
        dto.setLastError(err == null ? null : new ReasonDTO(err.name(), err.message, a.getLastErrorAt()));
        dto.setOrdersImported(x.ordersImported() == null ? new OrdersImportedDTO(0, 0) : x.ordersImported());
    }

    /** Tóm tắt lượt đồng bộ gần nhất. */
    @Mapping(target = "runId", source = "id")
    LastSyncDTO toLastSync(GmailSyncRun run);

    /* ------------------------------- Lượt ------------------------------- */

    /** Một lượt đồng bộ. */
    @Mapping(target = "triggeredBy", ignore = true)
    @Mapping(target = "durationMs", ignore = true)
    @Mapping(target = "error", ignore = true)
    @Mapping(target = "joined", ignore = true)
    SyncRunDTO toRunDto(GmailSyncRun run, @Context UserRefDTO triggeredBy);

    /** Gán lý do và người kích hoạt. */
    @AfterMapping
    default void fillRun(GmailSyncRun r, @MappingTarget SyncRunDTO dto, @Context UserRefDTO triggeredBy) {
        dto.setTriggeredBy(triggeredBy);
        if (r.getStartedAt() != null && r.getFinishedAt() != null) {
            dto.setDurationMs(Duration.between(r.getStartedAt(), r.getFinishedAt()).toMillis());
        }
        dto.setError(toReason(GmailReasonCode.parse(r.getErrorCode())));
    }

    /** Chi tiết lượt đồng bộ kèm từng email. */
    @Mapping(target = "triggeredBy", ignore = true)
    @Mapping(target = "durationMs", ignore = true)
    @Mapping(target = "error", ignore = true)
    @Mapping(target = "joined", ignore = true)
    @Mapping(target = "previouslyKnownCount", ignore = true)
    @Mapping(target = "items", source = "items")
    SyncRunDetailDTO toRunDetailDto(GmailSyncRun run, List<SyncRunItemDTO> items, @Context UserRefDTO triggeredBy);

    /** Gán lý do và người kích hoạt cho bản chi tiết. */
    @AfterMapping
    default void fillRunDetail(GmailSyncRun r, @MappingTarget SyncRunDetailDTO dto, @Context UserRefDTO triggeredBy) {
        fillRun(r, dto, triggeredBy);
        long duplicates = dto.getItems() == null ? 0 : dto.getItems().stream()
                .filter(i -> i.getOutcome() == com.familyfinance.domain.enumtype.GmailRunItemOutcome.DUPLICATE).count();
        dto.setPreviouslyKnownCount((int) Math.max(0, r.getSkippedCount() - duplicates));
    }

    /** Giá trị phụ của một email trong lượt. */
    record ItemExtras(GmailMessage message, String orderCode) {
    }

    /** Kết quả xử lý một email trong lượt đồng bộ. */
    @Mapping(target = "subject", ignore = true)
    @Mapping(target = "receivedAt", ignore = true)
    @Mapping(target = "reason", ignore = true)
    @Mapping(target = "orderCode", ignore = true)
    SyncRunItemDTO toItemDto(GmailSyncRunItem item, @Context ItemExtras extras);

    /** Gán thông tin email và đơn hàng liên quan. */
    @AfterMapping
    default void fillItem(GmailSyncRunItem i, @MappingTarget SyncRunItemDTO dto, @Context ItemExtras x) {
        if (x.message() != null) {
            dto.setSubject(x.message().getSubject());
            dto.setReceivedAt(x.message().getReceivedAt());
        }
        dto.setReason(toReason(GmailReasonCode.parse(i.getReasonCode())));
        dto.setOrderCode(x.orderCode());
    }

    /* ------------------------------- Email ------------------------------ */

    /** Giá trị phụ của một email lỗi: giới hạn tự xử lý và liên kết còn dùng được không. */
    record MessageExtras(int maxAutoAttempts, boolean linkUsable) {
    }

    /** Email trong danh sách cần xử lý. */
    @Mapping(target = "maxAutoAttempts", ignore = true)
    @Mapping(target = "autoRetryPending", ignore = true)
    @Mapping(target = "needsUser", ignore = true)
    @Mapping(target = "reason", ignore = true)
    GmailMessageDTO toMessageDto(GmailMessage message, @Context MessageExtras extras);

    /** Gán lý do và khả năng thử lại. */
    @AfterMapping
    default void fillMessage(GmailMessage m, @MappingTarget GmailMessageDTO dto, @Context MessageExtras x) {
        dto.setMaxAutoAttempts(x.maxAutoAttempts());
        boolean failed = m.getStatus() == com.familyfinance.domain.enumtype.GmailMessageStatus.FAILED;
        dto.setNeedsUser(failed && m.getAttempts() >= x.maxAutoAttempts());
        dto.setAutoRetryPending(failed && m.getAttempts() < x.maxAutoAttempts() && x.linkUsable());
        dto.setReason(toReason(GmailReasonCode.parse(m.getReasonCode())));
    }

    /* ----------------------------- Thiết lập ---------------------------- */

    /** Cài đặt đồng bộ của gia đình. */
    @Mapping(target = "updatedBy", ignore = true)
    GmailSyncSettingsDTO toSettingsDto(GmailSyncSettings settings, @Context UserRefDTO updatedBy);

    /** Gán người cập nhật cuối. */
    @AfterMapping
    default void fillSettings(@MappingTarget GmailSyncSettingsDTO dto, @Context UserRefDTO updatedBy) {
        dto.setUpdatedBy(updatedBy);
    }

    /* -------------------------------- Lý do ------------------------------ */

    /** Mã lý do kèm thông báo; null nếu không có. */
    default ReasonDTO toReason(GmailReasonCode code) {
        return code == null ? null : new ReasonDTO(code.name(), code.message, null);
    }
}
