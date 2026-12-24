package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailDisplayStatus;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** Một liên kết Gmail trên giao diện (009 contracts/api.md §B). Không có trường token (FR-015). */
@Data
@NoArgsConstructor
public class GmailLinkDTO {
    private Long id;
    private String email;
    private String label;
    /** Người liên kết hoặc kết nối lại gần nhất; null với liên kết có từ trước 009. */
    private UserRefDTO linkedBy;
    private Instant linkedAt;
    private boolean relinked;
    private GmailLinkStatus status;
    private GmailDisplayStatus displayStatus;
    private String displayLabel;
    private boolean attention;
    private boolean paused;
    private boolean autoSyncEnabled;
    private UUID currentRunId;
    private LastSyncDTO lastSync;
    private Instant lastSuccessAt;
    private Instant nextSyncAt;
    private ReasonDTO lastError;
    private int consecutiveFailures;
    private OrdersImportedDTO ordersImported;
}
