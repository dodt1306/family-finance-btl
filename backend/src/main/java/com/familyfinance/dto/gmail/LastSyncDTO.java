package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailSyncRunStatus;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** Tóm tắt lượt đồng bộ gần nhất trên thẻ Gmail. */
@Data
@NoArgsConstructor
public class LastSyncDTO {
    private UUID runId;
    private GmailSyncRunStatus status;
    private Instant startedAt;
    private Instant finishedAt;
    private int createdCount;
    private int failedCount;
}
