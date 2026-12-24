package com.familyfinance.service.family;

import com.familyfinance.domain.entity.FamilyActivity;
import com.familyfinance.domain.enumtype.FamilyActivityType;
import com.familyfinance.dto.family.ActivityPageDTO;
import com.familyfinance.dto.family.FamilyActivityDTO;
import com.familyfinance.mapper.FamilyMapper;
import com.familyfinance.repository.FamilyActivityRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 010 research R10: nhật ký hoạt động gia đình (chỉ ghi thêm). Ghi trong giao dịch của thao tác gọi. */
@Service
@RequiredArgsConstructor
public class FamilyActivityService {

    public static final int DEFAULT_PAGE = 50;
    public static final int MAX_PAGE = 100;

    private final FamilyActivityRepo repo;
    private final UserRepo userRepo;
    private final FamilyMapper mapper;
    private final FamilyContext familyContext;
    private final Clock clock;

    /** Ghi nhật ký tại thời điểm hiện tại. */
    public void record(UUID familyId, FamilyActivityType type, UUID actor, UUID target, UUID invitationId,
                       Map<String, Object> details) {
        record(familyId, type, actor, target, invitationId, details, clock.instant());
    }

    /**
     * contracts §C.6: một trang nhật ký, mới nhất trước. Tên người lấy cả người đã rời (formerMember = true),
     * để tên không biến mất khỏi lịch sử (FR-029).
     */
    @Transactional(readOnly = true)
    public ActivityPageDTO page(Long before, Integer size) {
        UUID familyId = familyContext.getCurrentFamilyId();
        int n = size == null ? DEFAULT_PAGE : Math.max(1, Math.min(MAX_PAGE, size));
        List<FamilyActivity> rows = repo.page(familyId, before, PageRequest.of(0, n + 1));
        boolean more = rows.size() > n;
        List<FamilyActivity> pageRows = more ? rows.subList(0, n) : rows;

        Set<UUID> ids = new HashSet<>();
        for (FamilyActivity a : pageRows) {
            if (a.getActorUserId() != null) ids.add(a.getActorUserId());
            if (a.getTargetUserId() != null) ids.add(a.getTargetUserId());
        }
        Map<UUID, UserRepo.UserDisplayRef> refs = userRepo.displayRefsInFamily(familyId, ids);
        List<FamilyActivityDTO> items = pageRows.stream()
                .map(a -> mapper.toActivityDto(a, refs))
                .toList();
        Long nextBefore = more ? pageRows.get(pageRows.size() - 1).getId() : null;
        return new ActivityPageDTO(items, nextBefore);
    }

    /** Ghi nhật ký với thời điểm cho trước. */
    public void record(UUID familyId, FamilyActivityType type, UUID actor, UUID target, UUID invitationId,
                       Map<String, Object> details, Instant occurredAt) {
        FamilyActivity a = new FamilyActivity();
        a.setFamilyId(familyId);
        a.setType(type);
        a.setActorUserId(actor);
        a.setTargetUserId(target);
        a.setInvitationId(invitationId);
        a.setDetails(details == null ? new HashMap<>() : new HashMap<>(details));
        a.setOccurredAt(occurredAt);
        repo.save(a);
    }
}
