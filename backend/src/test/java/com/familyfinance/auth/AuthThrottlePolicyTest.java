package com.familyfinance.auth;

import com.familyfinance.config.AuthProperties;
import com.familyfinance.domain.entity.AuthThrottle;
import com.familyfinance.service.auth.AuthThrottlePolicy;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** 010 T022: bộ đếm chống dò (research R6, FR-013). */
class AuthThrottlePolicyTest {

    private static final AuthProperties.Rule LOGIN = new AuthProperties.Rule(5, 15, 15);
    private static final Instant T0 = Instant.parse("2026-11-21T08:00:00Z");

    private static AuthThrottle fail(AuthThrottle current, Instant at) {
        return AuthThrottlePolicy.next(current, LOGIN, "login:user:x", at);
    }

    @Test
    void fourFailuresDoNotLock_fifthLocksFor15Minutes() {
        Clock clock = Clock.fixed(T0, ZoneOffset.UTC);
        AuthThrottle s = null;
        for (int i = 0; i < 4; i++) {
            s = fail(s, clock.instant().plusSeconds(i));
            assertThat(AuthThrottlePolicy.evaluate(s, clock.instant().plusSeconds(i)).locked()).isFalse();
        }
        Instant fifth = T0.plusSeconds(10);
        s = fail(s, fifth);
        assertThat(s.getAttempts()).isEqualTo(5);
        AuthThrottlePolicy.Decision d = AuthThrottlePolicy.evaluate(s, fifth);
        assertThat(d.locked()).isTrue();
        assertThat(d.retryAfterSeconds()).isEqualTo(Duration.ofMinutes(15).toSeconds());
    }

    @Test
    void lockExpiresAfter15Minutes() {
        AuthThrottle s = null;
        for (int i = 0; i < 5; i++) {
            s = fail(s, T0);
        }
        assertThat(AuthThrottlePolicy.evaluate(s, T0.plus(Duration.ofMinutes(14))).locked()).isTrue();
        assertThat(AuthThrottlePolicy.evaluate(s, T0.plus(Duration.ofMinutes(15))).locked()).isFalse();
    }

    @Test
    void failureAfterWindowRestartsAtOne() {
        AuthThrottle s = fail(null, T0);
        s = fail(s, T0.plus(Duration.ofMinutes(5)));
        assertThat(s.getAttempts()).isEqualTo(2);
        s = fail(s, T0.plus(Duration.ofMinutes(16)));
        assertThat(s.getAttempts()).isEqualTo(1);
        assertThat(s.getWindowStartedAt()).isEqualTo(T0.plus(Duration.ofMinutes(16)));
    }

    @Test
    void failureAfterLockExpiredRestartsAtOne() {
        AuthThrottle s = null;
        for (int i = 0; i < 5; i++) {
            s = fail(s, T0);
        }
        s = fail(s, T0.plus(Duration.ofMinutes(15)));
        assertThat(s.getAttempts()).isEqualTo(1);
        assertThat(s.getLockedUntil()).isNull();
    }
}
