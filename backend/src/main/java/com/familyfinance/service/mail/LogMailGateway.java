package com.familyfinance.service.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 010 research R12: chế độ phát triển — ghi thư ra log thay vì gửi (lấy liên kết đặt lại mật khẩu từ log).
 * Không bao giờ có mật khẩu trong thư (FR-040).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log", matchIfMissing = true)
public class LogMailGateway implements MailGateway {

    /** Ghi thư ra log thay vì gửi thật (môi trường phát triển). */
    @Override
    public void send(String to, String subject, String text, String html) {
        log.info("MAIL to={} subject={}\n{}", to, subject, text);
    }
}
