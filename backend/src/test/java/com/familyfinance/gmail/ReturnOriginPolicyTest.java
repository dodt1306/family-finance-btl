package com.familyfinance.gmail;

import com.familyfinance.common.BusinessException;
import com.familyfinance.config.GoogleOAuthProperties;
import com.familyfinance.service.gmail.ReturnOriginPolicy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 009 T042 (research R2a): chuẩn hóa và so khớp địa chỉ quay về. JUnit thuần. */
class ReturnOriginPolicyTest {

    private final ReturnOriginPolicy policy = new ReturnOriginPolicy(props());

    private static GoogleOAuthProperties props() {
        GoogleOAuthProperties p = new GoogleOAuthProperties();
        p.setAllowedReturnOrigins(List.of("https://home.choi.one", "http://192.168.10.45:5173", "http://localhost:5173/"));
        p.setDefaultReturnOrigin("https://home.choi.one");
        return p;
    }

    @Test
    void normalizes() {
        assertThat(ReturnOriginPolicy.normalize("HTTPS://Home.Choi.One/")).contains("https://home.choi.one");
        assertThat(ReturnOriginPolicy.normalize("https://home.choi.one:443")).contains("https://home.choi.one");
        assertThat(ReturnOriginPolicy.normalize("http://192.168.10.45:5173/settings?x=1"))
                .contains("http://192.168.10.45:5173");
        assertThat(ReturnOriginPolicy.normalize("http://localhost:80/")).contains("http://localhost");
    }

    @Test
    void rejectsMalformedOrDangerous() {
        assertThat(ReturnOriginPolicy.normalize("javascript:alert(1)")).isEmpty();
        assertThat(ReturnOriginPolicy.normalize("ftp://home.choi.one")).isEmpty();
        assertThat(ReturnOriginPolicy.normalize("https://user@home.choi.one")).isEmpty();
        assertThat(ReturnOriginPolicy.normalize("")).isEmpty();
        assertThat(ReturnOriginPolicy.normalize(null)).isEmpty();
        assertThat(ReturnOriginPolicy.normalize("//home.choi.one")).isEmpty();
    }

    @Test
    void allowsOnlyExactOrigins() {
        assertThat(policy.requireAllowed("http://192.168.10.45:5173/")).isEqualTo("http://192.168.10.45:5173");
        assertThat(policy.requireAllowed("http://localhost:5173")).isEqualTo("http://localhost:5173");
        assertThatThrownBy(() -> policy.requireAllowed("https://home.choi.one.evil.example"))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("GMAIL_RETURN_ORIGIN_NOT_ALLOWED");
        assertThatThrownBy(() -> policy.requireAllowed("http://192.168.10.45:5174"))
                .isInstanceOf(BusinessException.class);
        assertThat(policy.fallback()).isEqualTo("https://home.choi.one");
    }
}
