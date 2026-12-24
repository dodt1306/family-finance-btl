package com.familyfinance.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 009: tham số bộ máy đồng bộ Gmail (research R5, R7, R9, R10, R18). */
@ConfigurationProperties(prefix = "gmail.sync")
@Data
public class GmailSyncProperties {

    /** Tắt trong test: lượt tự động không chạy, test gọi GmailSyncService trực tiếp. */
    private boolean schedulerEnabled = true;
    private long tickMs = 60_000;
    /** Số email xử lý cùng lúc trong một lượt. */
    private int emailConcurrency = 2;
    private int maxListIds = 2000;
    private int maxProcessPerRun = 200;
    /** Số lần tự xử lý tối đa của một email, tính cả lần đầu (FR-024, SC-009). */
    private int maxAutoAttempts = 3;
    private int leaseMinutes = 10;
    private int retentionDays = 90;
    private int stateTtlMinutes = 10;
}
