package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailSyncRunStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** Một lượt đồng bộ (009 contracts/api.md §D). */
@Data
@NoArgsConstructor
public class SyncRunDTO {
    private UUID id;
    private Long linkId;
    private String mailboxEmail;
    private GmailSyncTrigger trigger;
    private UserRefDTO triggeredBy;
    private GmailSyncRunStatus status;
    private Instant startedAt;
    private Instant finishedAt;
    private Long durationMs;
    private int foundCount;
    private int createdCount;
    private int skippedCount;
    private int failedCount;
    private int pendingCount;
    private ReasonDTO error;
    /** true khi "Đồng bộ ngay" nhập vào lượt đang chạy thay vì tạo lượt mới (FR-019). */
    private boolean joined;
}
