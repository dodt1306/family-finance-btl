package com.familyfinance.auth;

import com.familyfinance.common.BusinessException;
import com.familyfinance.service.auth.PasswordPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 010 T021: quy tắc mật khẩu mới (research R5, FR-003). */
class PasswordPolicyTest {

    @Test
    void tooShortWithoutDigit() {
        assertThat(PasswordPolicy.violations("abcdefg", "dodt")).containsExactly("MIN_LENGTH", "NEEDS_DIGIT");
    }

    @Test
    void longEnoughButNoDigit() {
        assertThat(PasswordPolicy.violations("abcdefgh", "dodt")).containsExactly("NEEDS_DIGIT");
    }

    @Test
    void digitsOnlyNeedsLetter() {
        assertThat(PasswordPolicy.violations("12345678", "dodt")).containsExactly("NEEDS_LETTER");
    }

    @Test
    void validPassword() {
        assertThat(PasswordPolicy.violations("abcd1234", "dodt")).isEmpty();
        PasswordPolicy.require("matkhau2026", "test1");
    }

    @Test
    void tooManyCharacters() {
        String p = "a1".repeat(32) + "b"; // 65 ký tự
        assertThat(PasswordPolicy.violations(p, "dodt")).contains("MAX_LENGTH");
    }

    @Test
    void tooManyBytesWithVietnameseCharacters() {
        // 30 ký tự có dấu (mỗi ký tự 3 byte UTF-8) = 90 byte > 72 byte của BCrypt, dù chỉ 30 ký tự.
        String p = "ệ".repeat(29) + "1";
        assertThat(p.codePointCount(0, p.length())).isEqualTo(30);
        assertThat(PasswordPolicy.violations(p, "dodt")).containsExactly("MAX_LENGTH");
    }

    @Test
    void sameAsUsernameIgnoringCase() {
        assertThat(PasswordPolicy.violations("Botest2026", "botest2026")).containsExactly("SAME_AS_USERNAME");
    }

    @Test
    void requireThrowsWithRules() {
        assertThatThrownBy(() -> PasswordPolicy.require("abc", "dodt"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    BusinessException b = (BusinessException) e;
                    assertThat(b.getCode()).isEqualTo("PASSWORD_TOO_WEAK");
                    @SuppressWarnings("unchecked")
                    List<String> rules = (List<String>) ((Map<String, Object>) b.getDetails()).get("rules");
                    assertThat(rules).containsExactly("MIN_LENGTH", "NEEDS_DIGIT");
                });
    }
}
