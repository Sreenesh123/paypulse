package com.example.walletservice.service;

import com.example.api.util.LruKeyTracker;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

@Service
@Slf4j
public class RateLimitingService {

    private static final int MAX_TRACKED_LIMITERS = 10_000;

    private final RateLimiterRegistry rateLimiterRegistry;
    private final LruKeyTracker keyTracker;

    public RateLimitingService(RateLimiterRegistry rateLimiterRegistry) {
        this.rateLimiterRegistry = rateLimiterRegistry;
        this.keyTracker = new LruKeyTracker(MAX_TRACKED_LIMITERS, rateLimiterRegistry::remove);
    }

    public <T> T executeWithTransferLimit(String userId, Supplier<T> supplier) {
        return executeWithLimit("transfer-limiter", userId, supplier);
    }

    public <T> T executeWithBalanceModificationLimit(String userId, Supplier<T> supplier) {
        return executeWithLimit("balance-modification-limiter", userId, supplier);
    }

    public <T> T executeWithGetBalanceLimit(String userId, Supplier<T> supplier) {
        return executeWithLimit("get-balance-limiter", userId, supplier);
    }

    private <T> T executeWithLimit(String configName, String userId, Supplier<T> supplier) {
        String rateLimiterName = configName + "-" + userId;
        RateLimiter rateLimiter = rateLimiterRegistry.rateLimiter(rateLimiterName, configName);
        keyTracker.recordAccess(rateLimiterName);

        log.debug("Applying {} for user: {}", configName, userId);
        return rateLimiter.executeSupplier(supplier);
    }
}
