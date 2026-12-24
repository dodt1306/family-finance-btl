package com.familyfinance.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Cấu hình CORS: các địa chỉ giao diện được phép gọi API. */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    /** Khai báo origin, phương thức và header được phép cho mọi đường dẫn. */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(
                        "http://localhost:5173",
                        "http://localhost:8088",
                        "http://192.168.10.45:5173",
                        "https://home.choi.one"
                )
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS","PATCH")
                .allowedHeaders("*")
                .allowCredentials(true);
    }
}
