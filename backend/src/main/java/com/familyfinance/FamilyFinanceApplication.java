package com.familyfinance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Điểm khởi động của backend Family Finance (Spring Boot). */
@EnableScheduling
@SpringBootApplication
@ConfigurationPropertiesScan
public class FamilyFinanceApplication {

    /** Hàm main: khởi tạo Spring context và máy chủ web nhúng. */
    public static void main(String[] args) {
        SpringApplication.run(FamilyFinanceApplication.class, args);
    }

}
