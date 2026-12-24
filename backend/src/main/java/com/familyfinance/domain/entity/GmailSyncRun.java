package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.GmailSyncRunStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.util.UUID;

/** Một lượt đồng bộ Gmail (009 data-model §4). id do code gán và cũng là giá trị lease current_run_id. */
@Entity
@Table(name = "gmail_sync_runs")
@DynamicUpdate
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GmailSyncRun {

    @Id
    private UUID id;

    @Column(updatable = false)
    private UUID familyId;

    /** Không ghi lại khi cập nhật: DB tự đặt NULL khi hủy liên kết (ON DELETE SET NULL). */
    @Column(updatable = false)
    private Long linkId;
    /** Ảnh chụp địa chỉ lúc chạy: nhật ký vẫn đọc được sau khi hủy liên kết. */
    private String mailboxEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger")
    private GmailSyncTrigger trigger;

    private UUID triggeredByUserId;

    @Enumerated(EnumType.STRING)
    private GmailSyncRunStatus status;

    private Instant startedAt;
    private Instant finishedAt;
    private int foundCount;
    private int createdCount;
    private int skippedCount;
    private int failedCount;
    private int pendingCount;
    private String errorCode;
    private boolean hasChanges;
}
