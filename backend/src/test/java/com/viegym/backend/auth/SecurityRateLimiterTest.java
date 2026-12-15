package com.viegym.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cách tính thời gian chờ của bộ đếm bền vững (security_rate_limit_events). */
class SecurityRateLimiterTest {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    @Test
    void belowLimitIsAllowed() {
        assertThat(SecurityRateLimiter.retryAfter(List.of(NOW.minusSeconds(10), NOW.minusSeconds(20)), 3, WINDOW, NOW))
            .isZero();
    }

    @Test
    void atLimitWaitsUntilTheMaxthMostRecentLeavesTheWindow() {
        // Mới trước: lần thứ 3 tính từ mới nhất xảy ra 10 phút trước → còn 5 phút (+1 giây làm tròn lên).
        List<Instant> recent = List.of(NOW.minusSeconds(60), NOW.minusSeconds(300), NOW.minusSeconds(600));
        assertThat(SecurityRateLimiter.retryAfter(recent, 3, WINDOW, NOW)).isEqualTo(5 * 60 + 1);
    }

    @Test
    void waitIsAtLeastOneSecond() {
        List<Instant> recent = List.of(NOW.minus(WINDOW).plusMillis(1));
        assertThat(SecurityRateLimiter.retryAfter(recent, 1, WINDOW, NOW)).isEqualTo(1);
    }
}
