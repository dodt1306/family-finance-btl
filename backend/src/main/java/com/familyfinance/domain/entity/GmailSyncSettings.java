package com.familyfinance.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Thiết lập đồng bộ Gmail của một gia đình (009 data-model §3). Chưa có dòng thì dùng mặc định. */
@Entity
@Table(name = "gmail_sync_settings")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GmailSyncSettings {

    public static final boolean DEFAULT_AUTO_SYNC = true;
    public static final int DEFAULT_INTERVAL_MINUTES = 15;
    public static final int DEFAULT_LOOKBACK_DAYS = 30;

    @Id
    private UUID familyId;

    private boolean autoSyncEnabled;
    private int intervalMinutes;
    private int initialLookbackDays;
    private UUID updatedByUserId;
    private Instant updatedAt;

    /** Giá trị mặc định khi gia đình chưa lưu thiết lập (không lưu xuống DB). */
    public static GmailSyncSettings defaults(UUID familyId) {
        return GmailSyncSettings.builder()
                .familyId(familyId)
                .autoSyncEnabled(DEFAULT_AUTO_SYNC)
                .intervalMinutes(DEFAULT_INTERVAL_MINUTES)
                .initialLookbackDays(DEFAULT_LOOKBACK_DAYS)
                .build();
    }
}
