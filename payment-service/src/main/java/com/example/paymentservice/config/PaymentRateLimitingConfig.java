package com.example.paymentservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;

@Configuration
@Slf4j
public class PaymentRateLimitingConfig {

    @Value("${paypulse.rate-limit.transfer-per-minute:5}")
    private int transferLimitPerMinute = 5;

    @Bean
    public RateLimiterRegistry rateLimiterRegistry() {
        RateLimiterRegistry registry = RateLimiterRegistry.ofDefaults();
        registry.getEventPublisher()
                .onEntryAdded(event -> log.info("Rate limiter added: {}", event.getAddedEntry().getName()))
                .onEntryRemoved(event -> log.info("Rate limiter removed: {}", event.getRemovedEntry().getName()));
        return registry;
    }

    @Bean(name = "payment-transfer-limiter")
    public RateLimiter paymentTransferRateLimiter(RateLimiterRegistry registry) {
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitRefreshPeriod(Duration.ofMinutes(1))
                .limitForPeriod(transferLimitPerMinute)
                .timeoutDuration(Duration.ZERO)
                .build();

        registry.addConfiguration("payment-transfer-limiter", config);
        RateLimiter rateLimiter = registry.rateLimiter("payment-transfer-limiter", config);
        log.info("Payment transfer rate limiter configured: {} requests per minute per user", transferLimitPerMinute);
        return rateLimiter;
    }
}
