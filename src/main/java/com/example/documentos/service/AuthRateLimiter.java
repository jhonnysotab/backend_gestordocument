package com.example.documentos.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimiter {

    private static final long MIN_CLEANUP_AGE_MS = 60 * 60 * 1000L;

    private final int loginIpMaxAttempts;
    private final long loginIpWindowMs;
    private final int loginEmailMaxAttempts;
    private final long loginEmailWindowMs;
    private final int registerIpMaxAttempts;
    private final long registerIpWindowMs;
    private final int resendIpMaxAttempts;
    private final long resendIpWindowMs;
    private final int resendEmailMaxAttempts;
    private final long resendEmailWindowMs;
    private final int verifyIpMaxAttempts;
    private final long verifyIpWindowMs;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(
            @Value("${app.security.brute-force.login-ip-max-attempts:20}") int loginIpMaxAttempts,
            @Value("${app.security.brute-force.login-ip-window-seconds:600}") long loginIpWindowSeconds,
            @Value("${app.security.brute-force.login-email-max-attempts:5}") int loginEmailMaxAttempts,
            @Value("${app.security.brute-force.login-email-window-seconds:900}") long loginEmailWindowSeconds,
            @Value("${app.security.brute-force.register-ip-max-attempts:5}") int registerIpMaxAttempts,
            @Value("${app.security.brute-force.register-ip-window-seconds:3600}") long registerIpWindowSeconds,
            @Value("${app.security.brute-force.resend-ip-max-attempts:10}") int resendIpMaxAttempts,
            @Value("${app.security.brute-force.resend-ip-window-seconds:3600}") long resendIpWindowSeconds,
            @Value("${app.security.brute-force.resend-email-max-attempts:3}") int resendEmailMaxAttempts,
            @Value("${app.security.brute-force.resend-email-window-seconds:3600}") long resendEmailWindowSeconds,
            @Value("${app.security.brute-force.verify-ip-max-attempts:20}") int verifyIpMaxAttempts,
            @Value("${app.security.brute-force.verify-ip-window-seconds:600}") long verifyIpWindowSeconds) {
        this(loginIpMaxAttempts, loginIpWindowSeconds, loginEmailMaxAttempts, loginEmailWindowSeconds,
                registerIpMaxAttempts, registerIpWindowSeconds, resendIpMaxAttempts, resendIpWindowSeconds,
                resendEmailMaxAttempts, resendEmailWindowSeconds, verifyIpMaxAttempts, verifyIpWindowSeconds,
                Clock.systemUTC());
    }

    AuthRateLimiter(int loginIpMaxAttempts, long loginIpWindowSeconds,
                    int loginEmailMaxAttempts, long loginEmailWindowSeconds,
                    int registerIpMaxAttempts, long registerIpWindowSeconds,
                    int resendIpMaxAttempts, long resendIpWindowSeconds,
                    int resendEmailMaxAttempts, long resendEmailWindowSeconds,
                    int verifyIpMaxAttempts, long verifyIpWindowSeconds,
                    Clock clock) {
        this.loginIpMaxAttempts = loginIpMaxAttempts;
        this.loginIpWindowMs = loginIpWindowSeconds * 1000L;
        this.loginEmailMaxAttempts = loginEmailMaxAttempts;
        this.loginEmailWindowMs = loginEmailWindowSeconds * 1000L;
        this.registerIpMaxAttempts = registerIpMaxAttempts;
        this.registerIpWindowMs = registerIpWindowSeconds * 1000L;
        this.resendIpMaxAttempts = resendIpMaxAttempts;
        this.resendIpWindowMs = resendIpWindowSeconds * 1000L;
        this.resendEmailMaxAttempts = resendEmailMaxAttempts;
        this.resendEmailWindowMs = resendEmailWindowSeconds * 1000L;
        this.verifyIpMaxAttempts = verifyIpMaxAttempts;
        this.verifyIpWindowMs = verifyIpWindowSeconds * 1000L;
        this.clock = clock;
    }

    public void checkLoginAllowed(String ip, String email) {
        long now = clock.millis();
        assertBelowLimit("login-ip:" + keyPart(ip), loginIpMaxAttempts, loginIpWindowMs, now,
                "Demasiados intentos de acceso desde tu red. Inténtalo de nuevo más tarde.");
        if (hasText(email)) {
            assertBelowLimit("login-email:" + normalizeEmail(email), loginEmailMaxAttempts, loginEmailWindowMs, now,
                    "Demasiados intentos con este correo electrónico. Inténtalo de nuevo más tarde.");
        }
    }

    public void onLoginFailure(String ip, String email) {
        long now = clock.millis();
        increment("login-ip:" + keyPart(ip), loginIpWindowMs, now);
        if (hasText(email)) {
            increment("login-email:" + normalizeEmail(email), loginEmailWindowMs, now);
        }
    }

    public void onLoginSuccess(String email) {
        if (hasText(email)) {
            windows.remove("login-email:" + normalizeEmail(email));
        }
    }

    public void checkAndRecordRegister(String ip) {
        checkAndRecord("register-ip:" + keyPart(ip), registerIpMaxAttempts, registerIpWindowMs,
                "Demasiados registros desde tu red. Inténtalo de nuevo más tarde.");
    }

    public void checkAndRecordVerify(String ip) {
        checkAndRecord("verify-ip:" + keyPart(ip), verifyIpMaxAttempts, verifyIpWindowMs,
                "Demasiadas solicitudes. Inténtalo de nuevo más tarde.");
    }

    public void checkAndRecordResend(String ip, String email) {
        long now = clock.millis();
        int ipCount = increment("resend-ip:" + keyPart(ip), resendIpWindowMs, now);
        if (ipCount > resendIpMaxAttempts) {
            throw limit("Demasiadas solicitudes de verificación desde tu red.", "resend-ip:" + keyPart(ip), resendIpWindowMs, now);
        }
        String emailKey = "resend-email:" + normalizeEmail(email);
        int emailCount = increment(emailKey, resendEmailWindowMs, now);
        if (emailCount > resendEmailMaxAttempts) {
            throw limit("Has solicitado demasiados correos de verificación. Inténtalo más tarde.", emailKey, resendEmailWindowMs, now);
        }
    }

    @Scheduled(fixedDelayString = "${app.security.brute-force.cleanup-interval-ms:600000}")
    public void cleanup() {
        long now = clock.millis();
        windows.entrySet().removeIf(entry -> {
            Window window = entry.getValue();
            long lastTouch = window.lastTouch();
            return now - lastTouch > Math.max(window.durationMs(), MIN_CLEANUP_AGE_MS);
        });
    }

    private void checkAndRecord(String key, int maxAttempts, long windowMs, String message) {
        long now = clock.millis();
        int count = increment(key, windowMs, now);
        if (count > maxAttempts) {
            throw limit(message, key, windowMs, now);
        }
    }

    private void assertBelowLimit(String key, int maxAttempts, long windowMs, long now, String message) {
        Window window = windows.get(key);
        if (window != null && window.count(now) >= maxAttempts) {
            throw limit(message, key, windowMs, now);
        }
    }

    private RateLimitExceededException limit(String message, String key, long windowMs, long now) {
        Window window = windows.get(key);
        long retryAfter = window == null ? 60 : window.retryAfterSeconds(now, windowMs);
        return new RateLimitExceededException(message, retryAfter);
    }

    private int increment(String key, long windowMs, long now) {
        Window window = windows.compute(key, (k, existing) -> {
            Window target = existing == null ? new Window(now, windowMs) : existing;
            target.increment(now);
            return target;
        });
        return window.count(now);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String keyPart(String value) {
        return value == null || value.isBlank() ? "unknown" : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static final class Window {
        private long windowStart;
        private long lastTouch;
        private final long durationMs;
        private int count;

        Window(long now, long durationMs) {
            this.windowStart = now;
            this.lastTouch = now;
            this.durationMs = durationMs;
        }

        synchronized long lastTouch() {
            return lastTouch;
        }

        synchronized long durationMs() {
            return durationMs;
        }

        synchronized int increment(long now) {
            if (now - windowStart >= durationMs || now < windowStart) {
                windowStart = now;
                count = 0;
            }
            lastTouch = now;
            count++;
            return count;
        }

        synchronized int count(long now) {
            if (now - windowStart >= durationMs || now < windowStart) {
                return 0;
            }
            return count;
        }

        synchronized long retryAfterSeconds(long now, long windowMs) {
            long remainingMs = (windowStart + windowMs) - now;
            return Math.max(1L, (remainingMs + 999L) / 1000L);
        }
    }
}
