package com.familyfinance.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 010 research R12: chế độ gửi thư (log = ghi ra log, mặc định; smtp = gửi thật qua spring.mail.*). */
@ConfigurationProperties(prefix = "app.mail")
@Data
public class MailProperties {
    private String mode = "log";
    private String from = "Family Finance <no-reply@localhost>";
}
