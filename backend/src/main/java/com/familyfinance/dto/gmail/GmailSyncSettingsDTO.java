package com.familyfinance.dto.gmail;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Thiết lập đồng bộ của gia đình (009 contracts/api.md §F). */
@Data
@NoArgsConstructor
public class GmailSyncSettingsDTO {
    private boolean autoSyncEnabled;
    private int intervalMinutes;
    private int initialLookbackDays;
    private Instant updatedAt;
    private UserRefDTO updatedBy;
}
