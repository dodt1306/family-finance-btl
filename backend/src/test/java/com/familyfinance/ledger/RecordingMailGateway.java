package com.familyfinance.ledger;

import com.familyfinance.service.mail.MailGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** 010 T099: thay MailGateway trong test: ghi lại thư thay vì gửi; failNext giả lập dịch vụ thư lỗi. */
@TestConfiguration
public class RecordingMailGateway {

    public record Sent(String to, String subject, String text) {
    }

    public static final List<Sent> SENT = new CopyOnWriteArrayList<>();
    public static final AtomicBoolean FAIL_NEXT = new AtomicBoolean(false);

    @Bean
    @Primary
    MailGateway recordingMailGateway() {
        return (to, subject, text, html) -> {
            if (FAIL_NEXT.getAndSet(false)) {
                throw new IllegalStateException("SMTP giả lập lỗi");
            }
            SENT.add(new Sent(to, subject, text));
        };
    }

    public static List<Sent> to(String address) {
        return SENT.stream().filter(s -> s.to().equalsIgnoreCase(address)).toList();
    }
}
