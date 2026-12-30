package com.example.paymentservice.service;

import com.example.api.util.LruKeyTracker;
import com.example.paymentservice.config.PaymentRateLimitingConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PaymentRateLimitingService Unit Tests")
class PaymentRateLimitingServiceTest {

    @Test
    @DisplayName("Should fail fast with RequestNotPermitted when per-user transfer limit is exceeded")
    void failsFastWhenLimitExceeded() {
        PaymentRateLimitingConfig config = new PaymentRateLimitingConfig();
        RateLimiterRegistry registry = config.rateLimiterRegistry();
        config.paymentTransferRateLimiter(registry);
        PaymentRateLimitingService service = new PaymentRateLimitingService(registry);

        String userId = "user-1";
        for (int i = 0; i < 5; i++) {
            assertThat(service.executeWithPaymentTransferLimit(userId, () -> true)).isTrue();
        }

        long startNanos = System.nanoTime();
        assertThatThrownBy(() -> service.executeWithPaymentTransferLimit(userId, () -> true))
            .isInstanceOf(RequestNotPermitted.class);
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;

        assertThat(elapsedMs).isLessThan(1000L);
    }

    @Test
    @DisplayName("LruKeyTracker should evict least-recently-used key when capacity is exceeded")
    void lruKeyTrackerEvictsOldestEntry() {
        List<String> evicted = new ArrayList<>();
        LruKeyTracker tracker = new LruKeyTracker(2, evicted::add);

        tracker.recordAccess("k1");
        tracker.recordAccess("k2");
        tracker.recordAccess("k1");
        tracker.recordAccess("k3");

        assertThat(tracker.size()).isEqualTo(2);
        assertThat(evicted).containsExactly("k2");
    }
}
