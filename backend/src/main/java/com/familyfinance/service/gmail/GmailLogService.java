package com.familyfinance.service.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.entity.GmailSyncRun;
import com.familyfinance.domain.entity.GmailSyncRunItem;
import com.familyfinance.domain.entity.Order;
import com.familyfinance.dto.gmail.SyncRunDTO;
import com.familyfinance.dto.gmail.SyncRunDetailDTO;
import com.familyfinance.dto.gmail.SyncRunItemDTO;
import com.familyfinance.dto.gmail.SyncRunPageDTO;
import com.familyfinance.dto.gmail.UserRefDTO;
import com.familyfinance.mapper.GmailMapper;
import com.familyfinance.mapper.GmailMapper.ItemExtras;
import com.familyfinance.repository.*;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** 009 US2 (FR-022, FR-023): nhật ký đồng bộ và chi tiết từng lượt. DTO dựng qua {@link GmailMapper}. */
@Service
@RequiredArgsConstructor
public class GmailLogService {

    private static final int MAX_PAGE_SIZE = 50;

    private final GmailSyncRunRepo runRepo;
    private final GmailSyncRunItemRepo itemRepo;
    private final GmailMessageRepo messageRepo;
    private final OrderRepo orderRepo;
    private final UserRepo userRepo;
    private final FamilyContext familyContext;
    private final GmailSyncProperties props;
    private final GmailMapper mapper;

    /** Lịch sử đồng bộ theo trang, có thể chỉ lấy lượt có thay đổi. */
    @Transactional(readOnly = true)
    public SyncRunPageDTO listRuns(Long linkId, boolean onlyChanges, int page, int size) {
        UUID familyId = familyContext.getCurrentFamilyId();
        int s = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        Page<GmailSyncRun> p = runRepo.search(familyId, linkId, onlyChanges, PageRequest.of(Math.max(0, page), s));
        Map<UUID, UserRepo.UserDisplayRef> names = userRepo.displayRefsInFamily(familyId, p.getContent().stream()
                .map(GmailSyncRun::getTriggeredByUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<SyncRunDTO> items = p.getContent().stream()
                .map(r -> mapper.toRunDto(r, UserRefDTO.of(r.getTriggeredByUserId(), names)))
                .toList();
        return new SyncRunPageDTO(items, p.getNumber(), s, p.hasNext());
    }

    /** Chi tiết một lượt đồng bộ kèm từng email. */
    @Transactional(readOnly = true)
    public SyncRunDetailDTO getRun(UUID runId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        GmailSyncRun run = runRepo.findByIdAndFamilyId(runId, familyId)
                .orElseThrow(() -> new BusinessException("GMAIL_RUN_NOT_FOUND", "Không tìm thấy lượt đồng bộ"));
        List<GmailSyncRunItem> items = itemRepo.findByRunIdOrderByProcessedAtAscIdAsc(runId);
        Map<Long, GmailMessage> messages = messageRepo.findByIdIn(items.stream().map(GmailSyncRunItem::getMessageRef)
                .collect(Collectors.toSet())).stream().collect(Collectors.toMap(GmailMessage::getId, m -> m));
        Map<Integer, String> codes = orderRepo.findByIdIn(items.stream().map(GmailSyncRunItem::getOrderId)
                        .filter(Objects::nonNull).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Order::getId, o -> Objects.toString(o.getOrderId(), "")));
        List<SyncRunItemDTO> dtos = items.stream()
                .map(i -> mapper.toItemDto(i, new ItemExtras(messages.get(i.getMessageRef()),
                        i.getOrderId() == null ? null : codes.get(i.getOrderId()))))
                .toList();
        Map<UUID, UserRepo.UserDisplayRef> names = run.getTriggeredByUserId() == null ? Map.of()
                : userRepo.displayRefsInFamily(familyId, List.of(run.getTriggeredByUserId()));
        return mapper.toRunDetailDto(run, dtos, UserRefDTO.of(run.getTriggeredByUserId(), names));
    }

    /** Dọn nhật ký quá hạn lưu trữ (research R18). Gọi từ scheduler. */
    @Transactional
    public int purgeOldRuns() {
        return runRepo.deleteOlderThan(Instant.now().minus(props.getRetentionDays(), ChronoUnit.DAYS));
    }
}
