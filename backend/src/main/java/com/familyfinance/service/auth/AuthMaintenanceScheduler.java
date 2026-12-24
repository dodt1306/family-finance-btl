package com.familyfinance.service.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 010 contracts §E: lịch bảo trì xác thực. Tắt bằng app.auth.scheduler-enabled=false (test gọi
 * AuthMaintenanceService trực tiếp).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.auth.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class AuthMaintenanceScheduler {

    private final AuthMaintenanceService maintenance;

    /** Hằng giờ: lời mời quá hạn → EXPIRED. */
    @Scheduled(cron = "0 5 * * * *")
    public void expireInvitations() {
        maintenance.expireInvitations();
    }

    /** Hằng ngày 03:30: dọn phiên, bộ đếm, token cũ. */
    @Scheduled(cron = "0 30 3 * * *")
    public void cleanup() {
        maintenance.cleanup();
    }
}
