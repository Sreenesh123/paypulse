package com.example.walletservice.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import lombok.extern.slf4j.Slf4j;

@Configuration
@Slf4j
public class RateLimitingConfig {

    @Value("${paypulse.rate-limit.transfer-per-minute:5}")
    private int transferLimitPerMinute = 5;

    @Value("${paypulse.rate-limit.balance-modification-per-minute:10}")
    private int balanceModificationLimitPerMinute = 10;

    @Value("${paypulse.rate-limit.get-balance-per-minute:100}")
    private int getBalanceLimitPerMinute = 100;

    @Bean
    public RateLimiterRegistry rateLimiterRegistry() {
        RateLimiterRegistry registry = RateLimiterRegistry.ofDefaults();
        registry.getEventPublisher()
                .onEntryAdded(event -> log.info("Rate limiter added: {}", event.getAddedEntry().getName()))
                .onEntryRemoved(event -> log.info("Rate limiter removed: {}", event.getRemovedEntry().getName()));
        return registry;
    }

    @Bean(name = "transfer-limiter")
    public RateLimiter transferRateLimiter(RateLimiterRegistry registry) {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .limitForPeriod(transferLimitPerMinute)
                .timeoutDuration(Duration.ZERO)
                .build();

        registry.addConfiguration("transfer-limiter", config);
        RateLimiter rateLimiter = registry.rateLimiter("transfer-limiter", config);
        log.info("Transfer rate limiter configured: {} requests per minute", transferLimitPerMinute);
        return rateLimiter;
    }

    @Bean(name = "balance-modification-limiter")
    public RateLimiter balanceModificationRateLimiter(RateLimiterRegistry registry) {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .limitForPeriod(balanceModificationLimitPerMinute)
                .timeoutDuration(Duration.ZERO)
                .build();

        registry.addConfiguration("balance-modification-limiter", config);
        RateLimiter rateLimiter = registry.rateLimiter("balance-modification-limiter", config);
        log.info("Balance modification rate limiter configured: {} requests per minute", balanceModificationLimitPerMinute);
        return rateLimiter;
    }

    @Bean(name = "get-balance-limiter")
    public RateLimiter getBalanceRateLimiter(RateLimiterRegistry registry) {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .limitForPeriod(getBalanceLimitPerMinute)
                .timeoutDuration(Duration.ZERO)
                .build();

        registry.addConfiguration("get-balance-limiter", config);
        RateLimiter rateLimiter = registry.rateLimiter("get-balance-limiter", config);
        log.info("Get balance rate limiter configured: {} requests per minute", getBalanceLimitPerMinute);
        return rateLimiter;
    }
}
