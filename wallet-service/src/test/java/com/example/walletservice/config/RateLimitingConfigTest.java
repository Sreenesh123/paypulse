package com.example.walletservice.config;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;

@ExtendWith(MockitoExtension.class)
@DisplayName("Rate Limiting Configuration Tests")
class RateLimitingConfigTest {

    private RateLimiterRegistry registry;
    private RateLimitingConfig config;

    @BeforeEach
    void setUp() {
        config = new RateLimitingConfig();
        registry = config.rateLimiterRegistry();
    }

    @Nested
    @DisplayName("Transfer Rate Limiter Tests")
    class TransferLimiterTests {

        private RateLimiter transferLimiter;

        @BeforeEach
        void setUp() {
            transferLimiter = config.transferRateLimiter(registry);
        }

        @DisplayName("Should allow first 5 requests within limit")
        @Test
        void testTransferLimiterAllowsRequestsWithinLimit() {
            for (int i = 0; i < 5; i++) {
                assertTrue(transferLimiter.executeSupplier(() -> true),
                        "Request " + (i + 1) + " should be allowed");
            }
        }

        @DisplayName("Should reject 6th request when limit exceeded")
        @Test
        void testTransferLimiterRejectsRequestsOverLimit() {
            for (int i = 0; i < 5; i++) {
                transferLimiter.executeSupplier(() -> true);
            }

            assertThrows(RequestNotPermitted.class, () -> {
                transferLimiter.executeSupplier(() -> true);
            }, "6th request should be rejected");
        }

        @DisplayName("Should have correct configuration")
        @Test
        void testTransferLimiterConfiguration() {
            assertEquals(5, transferLimiter.getRateLimiterConfig().getLimitForPeriod(),
                    "Transfer limiter should allow 5 requests");
            assertEquals(Duration.ofMinutes(1),
                    transferLimiter.getRateLimiterConfig().getLimitRefreshPeriod(),
                    "Transfer limiter should refresh every 1 minute");
        }
    }

    @Nested
    @DisplayName("Balance Modification Rate Limiter Tests")
    class BalanceModificationLimiterTests {

        private RateLimiter balanceModificationLimiter;

        @BeforeEach
        void setUp() {
            balanceModificationLimiter = config.balanceModificationRateLimiter(registry);
        }

        @DisplayName("Should allow first 10 requests within limit")
        @Test
        void testBalanceModificationLimiterAllowsRequestsWithinLimit() {
            for (int i = 0; i < 10; i++) {
                assertTrue(balanceModificationLimiter.executeSupplier(() -> true),
                        "Request " + (i + 1) + " should be allowed");
            }
        }

        @DisplayName("Should reject 11th request when limit exceeded")
        @Test
        void testBalanceModificationLimiterRejectsRequestsOverLimit() {
            for (int i = 0; i < 10; i++) {
                balanceModificationLimiter.executeSupplier(() -> true);
            }

            assertThrows(RequestNotPermitted.class, () -> {
                balanceModificationLimiter.executeSupplier(() -> true);
            }, "11th request should be rejected");
        }

        @DisplayName("Should have correct configuration")
        @Test
        void testBalanceModificationLimiterConfiguration() {
            assertEquals(10, balanceModificationLimiter.getRateLimiterConfig().getLimitForPeriod(),
                    "Balance modification limiter should allow 10 requests");
        }
    }

    @Nested
    @DisplayName("Get Balance Rate Limiter Tests")
    class GetBalanceLimiterTests {

        private RateLimiter getBalanceLimiter;

        @BeforeEach
        void setUp() {
            getBalanceLimiter = config.getBalanceRateLimiter(registry);
        }

        @DisplayName("Should allow first 100 requests within limit")
        @Test
        void testGetBalanceLimiterAllowsRequestsWithinLimit() {
            for (int i = 0; i < 100; i++) {
                assertTrue(getBalanceLimiter.executeSupplier(() -> true),
                        "Request " + (i + 1) + " should be allowed");
            }
        }

        @DisplayName("Should reject 101st request when limit exceeded")
        @Test
        void testGetBalanceLimiterRejectsRequestsOverLimit() {
            for (int i = 0; i < 100; i++) {
                getBalanceLimiter.executeSupplier(() -> true);
            }

            assertThrows(RequestNotPermitted.class, () -> {
                getBalanceLimiter.executeSupplier(() -> true);
            }, "101st request should be rejected");
        }

        @DisplayName("Should have correct configuration")
        @Test
        void testGetBalanceLimiterConfiguration() {
            assertEquals(100, getBalanceLimiter.getRateLimiterConfig().getLimitForPeriod(),
                    "Get balance limiter should allow 100 requests");
        }
    }

    @Nested
    @DisplayName("Rate Limiter Isolation Tests")
    class RateLimiterIsolationTests {

        @DisplayName("Should isolate limits between different rate limiters")
        @Test
        void testRateLimitersAreIsolated() {
            RateLimiter transferLimiter = config.transferRateLimiter(registry);
            RateLimiter balanceLimiter = config.balanceModificationRateLimiter(registry);

            for (int i = 0; i < 5; i++) {
                transferLimiter.executeSupplier(() -> true);
            }

            assertTrue(balanceLimiter.executeSupplier(() -> true),
                    "Balance limiter should not be affected by transfer limiter exhaustion");
        }

        @DisplayName("Should maintain separate limits for each operation type")
        @Test
        void testSeparateLimitsForDifferentOperations() {
            RateLimiter transferLimiter = config.transferRateLimiter(registry);
            RateLimiter balanceLimiter = config.balanceModificationRateLimiter(registry);
            RateLimiter getBalanceLimiter = config.getBalanceRateLimiter(registry);

            assertEquals(5, transferLimiter.getRateLimiterConfig().getLimitForPeriod());
            assertEquals(10, balanceLimiter.getRateLimiterConfig().getLimitForPeriod());
            assertEquals(100, getBalanceLimiter.getRateLimiterConfig().getLimitForPeriod());
        }
    }
}
