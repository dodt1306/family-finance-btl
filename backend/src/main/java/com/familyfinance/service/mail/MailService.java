package com.familyfinance.service.mail;

import com.familyfinance.domain.entity.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.function.Consumer;

/**
 * 010 research R12: gửi thư bất đồng bộ trên mailExecutor. Lỗi gửi chỉ ghi log (không kèm nội dung thư)
 * và báo qua onResult; không bao giờ ném ra người dùng.
 */
@Slf4j
@Service
public class MailService {

    private final MailGateway gateway;
    private final TaskExecutor executor;
    private final Clock clock;

    /** Nhận cổng gửi thư và nhóm luồng nền. */
    public MailService(MailGateway gateway, @Qualifier("mailExecutor") TaskExecutor executor, Clock clock) {
        this.gateway = gateway;
        this.executor = executor;
        this.clock = clock;
    }

    /** Gửi thư ở luồng nền, báo kết quả qua onResult. */
    public void sendAsync(String to, MailTemplates.Mail mail, Consumer<Boolean> onResult) {
        if (to == null || to.isBlank()) {
            if (onResult != null) {
                onResult.accept(false);
            }
            return;
        }
        executor.execute(() -> onResult(sendNow(to, mail), onResult));
    }

    /** Gửi ngay trên luồng hiện tại (đã ở mailExecutor); true = thành công. */
    public boolean sendNow(String to, MailTemplates.Mail mail) {
        try {
            gateway.send(to, mail.subject(), mail.text(), mail.html());
            return true;
        } catch (RuntimeException e) {
            log.error("Gửi thư thất bại (tiêu đề: {}): {}", mail.subject(), e.getClass().getSimpleName() + ": " + e.getMessage());
            return false;
        }
    }

    /** FR-037: thư báo "Mật khẩu của bạn vừa được thay đổi". */
    public void sendPasswordChanged(User user) {
        sendAsync(user.getEmail(),
                MailTemplates.passwordChanged(user.effectiveName(), user.getUsername(), clock.instant()), null);
    }

    /** FR-038: thư báo đổi email, gửi tới email CŨ. */
    public void sendEmailChanged(User user, String oldEmail) {
        sendAsync(oldEmail, MailTemplates.emailChanged(user.effectiveName(), user.getUsername(),
                MailTemplates.maskEmail(user.getEmail()), clock.instant()), null);
    }

    /** Gọi hàm nhận kết quả nếu có. */
    private static void onResult(boolean ok, Consumer<Boolean> onResult) {
        if (onResult != null) {
            onResult.accept(ok);
        }
    }
}
