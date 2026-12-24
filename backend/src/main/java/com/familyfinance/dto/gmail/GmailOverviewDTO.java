package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Dải tổng quan mục Kết nối Gmail + dấu cảnh báo menu (009 contracts/api.md §B). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GmailOverviewDTO {
    private boolean configured;
    private long linkCount;
    private Instant lastSyncAt;
    private long ordersFromEmail30d;
    /** "Email lỗi": mọi email FAILED. */
    private long failedEmails;
    private ActionRequiredDTO actionRequired;
}
