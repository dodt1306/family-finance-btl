package com.familyfinance.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 009 research R5, R10: hai executor riêng cho đồng bộ Gmail.
 * <ul>
 *   <li>{@code gmailSyncExecutor}: chạy các lượt (tự động / "Đồng bộ ngay"), tối đa 2 lượt cùng lúc.</li>
 *   <li>{@code gmailEmailExecutor}: xử lý email trong một lượt; tách riêng để lượt không chờ chính pool của nó.</li>
 * </ul>
 */
@Configuration
public class GmailExecutorConfig {

    /** Nhóm luồng chạy các lượt đồng bộ hộp thư (2 luồng). */
    @Bean(name = "gmailSyncExecutor")
    public ThreadPoolTaskExecutor gmailSyncExecutor() {
        return executor(2, 50, "gmail-sync-");
    }

    /** Nhóm luồng xử lý từng email; số luồng theo cấu hình email-concurrency. */
    @Bean(name = "gmailEmailExecutor")
    public ThreadPoolTaskExecutor gmailEmailExecutor(GmailSyncProperties props) {
        return executor(Math.max(1, props.getEmailConcurrency()) * 2, 100, "gmail-email-");
    }

    /** Tạo nhóm luồng cố định, chờ việc đang chạy tối đa 30 giây khi tắt ứng dụng. */
    private static ThreadPoolTaskExecutor executor(int threads, int queue, String prefix) {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        ex.setCorePoolSize(threads);
        ex.setMaxPoolSize(threads);
        ex.setQueueCapacity(queue);
        ex.setThreadNamePrefix(prefix);
        ex.setWaitForTasksToCompleteOnShutdown(true);
        ex.setAwaitTerminationSeconds(30);
        ex.initialize();
        return ex;
    }
}
