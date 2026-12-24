package com.familyfinance.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 010 research R11, R12: executor gửi thư / xử lý "Quên mật khẩu?" bất đồng bộ, để thời gian phản hồi không lộ
 * việc email có tồn tại hay không (SC-011).
 */
@Configuration
public class MailExecutorConfig {

    /** Nhóm luồng gửi thư nền, để yêu cầu của người dùng không phải chờ máy chủ thư. */
    @Bean(name = "mailExecutor")
    public ThreadPoolTaskExecutor mailExecutor() {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        ex.setCorePoolSize(2);
        ex.setMaxPoolSize(2);
        ex.setQueueCapacity(100);
        ex.setThreadNamePrefix("mail-");
        ex.setWaitForTasksToCompleteOnShutdown(true);
        ex.setAwaitTerminationSeconds(30);
        ex.initialize();
        return ex;
    }
}
