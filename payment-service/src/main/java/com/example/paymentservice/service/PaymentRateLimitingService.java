package com.example.paymentservice.service;

import com.example.api.util.LruKeyTracker;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

@Service
@Slf4j
public class PaymentRateLimitingService {

    private static final int MAX_TRACKED_LIMITERS = 10_000;

    private final RateLimiterRegistry rateLimiterRegistry;
    private final LruKeyTracker keyTracker;

    public PaymentRateLimitingService(RateLimiterRegistry rateLimiterRegistry) {
        this.rateLimiterRegistry = rateLimiterRegistry;
        this.keyTracker = new LruKeyTracker(MAX_TRACKED_LIMITERS, rateLimiterRegistry::remove);
    }

    public <T> T executeWithPaymentTransferLimit(String userId, Supplier<T> supplier) {
        String rateLimiterName = "payment-transfer-limiter-" + userId;
        RateLimiter rateLimiter = rateLimiterRegistry.rateLimiter(
            rateLimiterName,
            "payment-transfer-limiter"
        );
        keyTracker.recordAccess(rateLimiterName);

        log.debug("Applying payment transfer rate limit for user: {}", userId);
        return rateLimiter.executeSupplier(supplier);
    }
}
