package com.familyfinance.auth;

import com.familyfinance.service.mail.MailTemplates;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T098: mẫu thư (FR-039, FR-040). */
class MailTemplatesTest {

    private static final Instant WHEN = Instant.parse("2026-11-21T08:30:00Z");

    @Test
    void allTemplatesVietnamese_withUsername_andEscapedDisplayName() {
        List<MailTemplates.Mail> mails = List.of(
                MailTemplates.passwordReset("<b>X</b>", "dodt", "https://home.choi.one/?reset=abc", 60),
                MailTemplates.passwordChanged("<b>X</b>", "dodt", WHEN),
                MailTemplates.emailChanged("<b>X</b>", "dodt", MailTemplates.maskEmail("moi@example.com"), WHEN));
        for (MailTemplates.Mail m : mails) {
            assertThat(m.subject().toLowerCase()).containsAnyOf("mật khẩu", "email");
            assertThat(m.text().toLowerCase()).contains("tên đăng nhập", "dodt");
            assertThat(m.html()).contains("dodt").contains("&lt;b&gt;X&lt;/b&gt;").doesNotContain("<b>X</b>");
        }
    }

    @Test
    void resetMailContainsLinkAndValidity() {
        MailTemplates.Mail m = MailTemplates.passwordReset("Đô", "dodt", "https://home.choi.one/?reset=abc", 60);
        assertThat(m.text()).contains("https://home.choi.one/?reset=abc", "60 phút", "một lần");
        assertThat(m.html()).contains("href=\"https://home.choi.one/?reset=abc\"");
    }

    @Test
    void noPasswordAnywhere() {
        String secret = "matkhau2026";
        for (MailTemplates.Mail m : List.of(
                MailTemplates.passwordReset("Đô", "dodt", "https://x/?reset=t", 60),
                MailTemplates.passwordChanged("Đô", "dodt", WHEN),
                MailTemplates.emailChanged("Đô", "dodt", "mo***@example.com", WHEN))) {
            assertThat(m.subject() + m.text() + m.html()).doesNotContain(secret);
        }
    }

    @Test
    void maskEmail() {
        assertThat(MailTemplates.maskEmail("dodemo@example.com")).isEqualTo("do***@example.com");
        assertThat(MailTemplates.maskEmail("a@b.c")).isEqualTo("a***@b.c");
    }
}
