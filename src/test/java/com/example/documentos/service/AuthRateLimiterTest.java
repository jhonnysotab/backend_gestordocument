package com.example.documentos.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class AuthRateLimiterTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));

    private AuthRateLimiter limiter() {
        return new AuthRateLimiter(3, 600, 2, 900, 2, 3600, 3, 3600, 2, 3600, 2, 600, clock);
    }

    @Test
    void limitsLoginByEmailAcrossDifferentIps() {
        AuthRateLimiter limiter = limiter();
        limiter.checkLoginAllowed("1.1.1.1", "Ana@Example.com");
        limiter.onLoginFailure("1.1.1.1", "ana@example.com");

        limiter.checkLoginAllowed("2.2.2.2", "ana@example.com");
        limiter.onLoginFailure("2.2.2.2", "ANA@example.com");

        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLoginAllowed("3.3.3.3", "ana@example.com"));
        assertTrue(ex.getRetryAfterSeconds() > 0);

        assertDoesNotThrow(() -> limiter.checkLoginAllowed("3.3.3.3", "otra@example.com"));
    }

    @Test
    void limitsLoginByIpAcrossDifferentEmailsAndDoesNotClearIpOnSuccess() {
        AuthRateLimiter limiter = limiter();
        for (int i = 0; i < 3; i++) {
            limiter.checkLoginAllowed("9.9.9.9", "cuenta" + i + "@example.com");
            limiter.onLoginFailure("9.9.9.9", "cuenta" + i + "@example.com");
        }

        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLoginAllowed("9.9.9.9", "nueva@example.com"));

        limiter.onLoginSuccess("cuenta0@example.com");
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkLoginAllowed("9.9.9.9", "cuenta0@example.com"));

        assertDoesNotThrow(() -> limiter.checkLoginAllowed("8.8.8.8", "cuenta0@example.com"));
    }

    @Test
    void successClearsEmailCounterAndWindowExpiryResetsLimits() {
        AuthRateLimiter limiter = limiter();
        limiter.onLoginFailure("1.1.1.1", "ana@example.com");
        limiter.onLoginFailure("1.1.1.1", "ana@example.com");
        limiter.onLoginSuccess("ana@example.com");
        assertDoesNotThrow(() -> limiter.checkLoginAllowed("2.2.2.2", "ana@example.com"));

        limiter.onLoginFailure("1.1.1.1", "ana@example.com");
        clock.advance(Duration.ofMinutes(16));
        assertDoesNotThrow(() -> limiter.checkLoginAllowed("1.1.1.1", "ana@example.com"));
    }

    @Test
    void limitsRegisterResendAndVerifyEndpoints() {
        AuthRateLimiter limiter = limiter();
        limiter.checkAndRecordRegister("5.5.5.5");
        limiter.checkAndRecordRegister("5.5.5.5");
        assertThrows(RateLimitExceededException.class, () -> limiter.checkAndRecordRegister("5.5.5.5"));

        limiter.checkAndRecordResend("5.5.5.5", "a@example.com");
        limiter.checkAndRecordResend("5.5.5.5", "a@example.com");
        assertThrows(RateLimitExceededException.class,
                () -> limiter.checkAndRecordResend("5.5.5.5", "a@example.com"));

        limiter.checkAndRecordVerify("5.5.5.5");
        limiter.checkAndRecordVerify("5.5.5.5");
        assertThrows(RateLimitExceededException.class, () -> limiter.checkAndRecordVerify("5.5.5.5"));
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
