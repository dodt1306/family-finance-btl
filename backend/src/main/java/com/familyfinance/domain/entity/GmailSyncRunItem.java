package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Một email đã được xử lý trong một lượt (009 data-model §5). */
@Entity
@Table(name = "gmail_sync_run_items")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GmailSyncRunItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private UUID runId;
    /** gmail_messages.id */
    private Long messageRef;

    @Enumerated(EnumType.STRING)
    private GmailRunItemOutcome outcome;

    private String reasonCode;
    private Integer orderId;
    private Boolean autoAttached;
    private Instant processedAt;
}
