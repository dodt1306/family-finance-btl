package com.familyfinance.scheduler;

import com.familyfinance.config.GmailSyncProperties;
import com.familyfinance.domain.entity.GmailAccount;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.repository.GmailAccountRepo;
import com.familyfinance.repository.GmailOAuthStateRepo;
import com.familyfinance.service.gmail.GmailLogService;
import com.familyfinance.service.gmail.GmailSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 009 research R5, R18: tick mỗi 60 giây chọn các liên kết đến hạn theo thiết lập của gia đình và gửi vào executor.
 * Không còn xóa liên kết khi lỗi (FR-021) và không còn gọi Gmail mỗi 30 giây cho mọi liên kết.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GmailScheduler {

    private final GmailAccountRepo gmailAccountRepo;
    private final GmailOAuthStateRepo stateRepo;
    private final GmailSyncService syncService;
    private final GmailLogService logService;
    private final GmailSyncProperties props;

    /** Theo nhịp định sẵn, gửi các hộp thư đến hạn cho dịch vụ đồng bộ. */
    @Scheduled(fixedDelayString = "${gmail.sync.tick-ms:60000}", initialDelayString = "${gmail.sync.tick-ms:60000}")
    public void tick() {
        if (!props.isSchedulerEnabled()) {
            return;
        }
        for (Long id : gmailAccountRepo.findDueIds()) {
            GmailSyncTrigger trigger = gmailAccountRepo.findById(id)
                    .map(GmailAccount::getStatus)
                    .filter(s -> s == GmailLinkStatus.INITIAL_SYNC)
                    .map(s -> GmailSyncTrigger.INITIAL)
                    .orElse(GmailSyncTrigger.AUTO);
            syncService.submit(id, trigger, null);
        }
    }

    /** Dọn nhật ký quá hạn lưu trữ và phiên liên kết cũ, 3:30 sáng mỗi ngày. */
    @Scheduled(cron = "0 30 3 * * *")
    public void cleanup() {
        if (!props.isSchedulerEnabled()) {
            return;
        }
        int runs = logService.purgeOldRuns();
        int states = stateRepo.deleteExpired();
        log.info("Gmail: dọn {} lượt đồng bộ cũ, {} phiên liên kết hết hạn", runs, states);
    }
}
