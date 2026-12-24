package com.familyfinance.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/** "Hôm nay" theo giờ Việt Nam cho gợi ý cố định (spec 005, research R7); test thay bằng Clock.fixed. */
@Configuration
public class ClockConfig {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** Đồng hồ dùng chung theo múi giờ của ứng dụng; test có thể thay bằng đồng hồ cố định. */
    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }
}
