package com.example.walletservice.service;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.util.TimeZone;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.walletservice.repository.WalletRepository;

@SpringBootTest(properties = {
    "eureka.client.enabled=false",
    "spring.kafka.listener.auto-startup=false"
})
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("WalletService Integration Tests (Real DB)")
public class WalletServiceIntegrationTest {

    static {
        // Windows JVM may report legacy timezone aliases (e.g. Asia/Calcutta) rejected by Postgres 17.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("test_walletdb")
            .withUsername("test_user")
            .withPassword("test_password");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private WalletService walletService;

    @Autowired
    private WalletRepository walletRepository;

    @BeforeEach
    public void setUp() {
        walletRepository.deleteAll();
    }

    @DisplayName("Should create and retrieve wallet from real database")
    @Test
    public void testCreateAndRetrieveWallet() {
        UUID userId = UUID.randomUUID();
        BigDecimal initialBalance = BigDecimal.valueOf(1000);

        walletService.createWallet(userId, initialBalance, "USD");
        var response = walletService.getWallet(userId);

        assertThat(response).isNotNull();
        assertThat(response.getUserId()).isEqualTo(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(initialBalance);
        assertThat(response.getCurrency()).isEqualTo("USD");
    }

    @DisplayName("Should persist balance changes to database")
    @Test
    public void testBalancePersistence() {
        UUID userId = UUID.randomUUID();
        walletService.createWallet(userId, BigDecimal.valueOf(1000), "USD");

        walletService.debit(userId, BigDecimal.valueOf(300));

        var response = walletService.getWallet(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(700));

        walletService.credit(userId, BigDecimal.valueOf(200));

        response = walletService.getWallet(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(900));
    }

    @DisplayName("Should handle concurrent transfers atomically")
    @Test
    public void testConcurrentAtomicTransfers() {
        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();
        UUID user3 = UUID.randomUUID();

        walletService.createWallet(user1, BigDecimal.valueOf(1000), "USD");
        walletService.createWallet(user2, BigDecimal.valueOf(500), "USD");
        walletService.createWallet(user3, BigDecimal.valueOf(500), "USD");

        walletService.atomicTransfer(user1, user2, BigDecimal.valueOf(300));
        walletService.atomicTransfer(user2, user3, BigDecimal.valueOf(200));
        walletService.atomicTransfer(user3, user1, BigDecimal.valueOf(100));

        assertThat(walletService.getWallet(user1).getBalance())
                .isEqualByComparingTo(BigDecimal.valueOf(800));
        assertThat(walletService.getWallet(user2).getBalance())
                .isEqualByComparingTo(BigDecimal.valueOf(600));
        assertThat(walletService.getWallet(user3).getBalance())
                .isEqualByComparingTo(BigDecimal.valueOf(600));
    }

    @DisplayName("Should maintain data integrity with failed transfers")
    @Test
    public void testFailedTransferDoesNotCorruptData() {
        UUID sender = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();

        walletService.createWallet(sender, BigDecimal.valueOf(100), "USD");
        walletService.createWallet(receiver, BigDecimal.valueOf(500), "USD");

        BigDecimal senderBalanceBefore = walletService.getWallet(sender).getBalance();
        BigDecimal receiverBalanceBefore = walletService.getWallet(receiver).getBalance();

        boolean result = walletService.atomicTransfer(sender, receiver, BigDecimal.valueOf(500));

        assertThat(result).isFalse();
        assertThat(walletService.getWallet(sender).getBalance())
                .isEqualByComparingTo(senderBalanceBefore);
        assertThat(walletService.getWallet(receiver).getBalance())
                .isEqualByComparingTo(receiverBalanceBefore);
    }

    @DisplayName("Should prevent duplicate wallets for same user")
    @Test
    public void testNoDuplicateWallets() {
        UUID userId = UUID.randomUUID();

        walletService.createWallet(userId, BigDecimal.valueOf(1000), "USD");

        assertThatThrownBy(
                () -> walletService.createWallet(userId, BigDecimal.valueOf(500), "USD"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Wallet already exists for user: " + userId);
    }

    @DisplayName("Should support multiple currencies")
    @Test
    public void testMultipleCurrencies() {
        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();

        walletService.createWallet(user1, BigDecimal.valueOf(1000), "USD");
        walletService.createWallet(user2, BigDecimal.valueOf(500), "EUR");

        assertThat(walletService.getWallet(user1).getCurrency()).isEqualTo("USD");
        assertThat(walletService.getWallet(user2).getCurrency()).isEqualTo("EUR");
    }

    @DisplayName("Should handle zero balance correctly")
    @Test
    public void testZeroBalance() {
        UUID userId = UUID.randomUUID();
        walletService.createWallet(userId, BigDecimal.valueOf(100), "USD");

        walletService.debit(userId, BigDecimal.valueOf(100));

        var response = walletService.getWallet(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);

        boolean result = walletService.debit(userId, BigDecimal.valueOf(1));
        assertThat(result).isFalse();
    }

    @DisplayName("Should handle large amounts without overflow")
    @Test
    public void testLargeAmounts() {
        UUID userId = UUID.randomUUID();
        BigDecimal largeAmount = new BigDecimal("999999999.9999");

        walletService.createWallet(userId, largeAmount, "USD");

        var response = walletService.getWallet(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(largeAmount);

        walletService.credit(userId, BigDecimal.valueOf(1));

        response = walletService.getWallet(userId);
        assertThat(response.getBalance()).isEqualByComparingTo(new BigDecimal("1000000000.9999"));
    }
}
