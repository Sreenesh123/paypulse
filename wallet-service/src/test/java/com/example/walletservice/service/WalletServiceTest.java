package com.example.walletservice.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.api.dto.WalletResponse;
import com.example.walletservice.model.Wallet;
import com.example.walletservice.repository.WalletRepository;

@ExtendWith(MockitoExtension.class)
@DisplayName("WalletService Unit Tests")
public class WalletServiceTest {

    @Mock
    private WalletRepository walletRepository;

    private WalletService walletService;

    @BeforeEach
    public void setUp() {
        walletService = new WalletService(walletRepository);
    }

    @Nested
    @DisplayName("Get Wallet Tests")
    class GetWalletTests {

        @DisplayName("Should retrieve wallet when it exists")
        @Test
        public void testGetWalletSuccess() {
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet(userId, BigDecimal.valueOf(1000), "USD");
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.of(wallet));

            WalletResponse response = walletService.getWallet(userId);

            assertThat(response).isNotNull();
            assertThat(response.getUserId()).isEqualTo(userId);
            assertThat(response.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(1000));
            assertThat(response.getCurrency()).isEqualTo("USD");
            verify(walletRepository).findByUserId(userId);
        }

        @DisplayName("Should throw exception when wallet not found")
        @Test
        public void testGetWalletNotFound() {
            UUID userId = UUID.randomUUID();
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> walletService.getWallet(userId))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Wallet not found for user: " + userId);
            verify(walletRepository).findByUserId(userId);
        }
    }

    @Nested
    @DisplayName("Create Wallet Tests")
    class CreateWalletTests {

        @DisplayName("Should create wallet successfully when it doesn't exist")
        @Test
        public void testCreateWalletSuccess() {
            UUID userId = UUID.randomUUID();
            BigDecimal initialBalance = BigDecimal.valueOf(500);
            String currency = "USD";

            when(walletRepository.findByUserId(userId)).thenReturn(Optional.empty());

            Wallet savedWallet = new Wallet(userId, initialBalance, currency);
            when(walletRepository.save(any(Wallet.class))).thenReturn(savedWallet);

            WalletResponse response = walletService.createWallet(userId, initialBalance, currency);

            assertThat(response).isNotNull();
            assertThat(response.getUserId()).isEqualTo(userId);
            assertThat(response.getBalance()).isEqualByComparingTo(initialBalance);
            assertThat(response.getCurrency()).isEqualTo(currency);

            verify(walletRepository).findByUserId(userId);
            verify(walletRepository).save(any(Wallet.class));
        }

        @DisplayName("Should throw exception when wallet already exists")
        @Test
        public void testCreateWalletAlreadyExists() {
            UUID userId = UUID.randomUUID();
            Wallet existingWallet = new Wallet(userId, BigDecimal.valueOf(1000), "USD");
            when(walletRepository.findByUserId(userId)).thenReturn(Optional.of(existingWallet));

            assertThatThrownBy(
                    () -> walletService.createWallet(userId, BigDecimal.valueOf(500), "USD"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Wallet already exists for user: " + userId);

            verify(walletRepository).findByUserId(userId);
            verify(walletRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Debit Tests")
    class DebitTests {

        @DisplayName("Should debit wallet successfully with sufficient balance")
        @Test
        public void testDebitWithSufficientBalance() {
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet(userId, BigDecimal.valueOf(1000), "USD");
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(wallet)).thenReturn(wallet);

            boolean result = walletService.debit(userId, BigDecimal.valueOf(300));

            assertThat(result).isTrue();
            assertThat(wallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(700));
            verify(walletRepository).findByUserIdForUpdate(userId);
            verify(walletRepository).save(wallet);
        }

        @DisplayName("Should reject debit with insufficient balance")
        @Test
        public void testDebitWithInsufficientBalance() {
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet(userId, BigDecimal.valueOf(100), "USD");
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.of(wallet));

            boolean result = walletService.debit(userId, BigDecimal.valueOf(500));

            assertThat(result).isFalse();
            assertThat(wallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
            verify(walletRepository).findByUserIdForUpdate(userId);
            verify(walletRepository, never()).save(any());
        }

        @DisplayName("Should debit exactly the balance amount")
        @Test
        public void testDebitExactBalance() {
            UUID userId = UUID.randomUUID();
            BigDecimal balance = BigDecimal.valueOf(500);
            Wallet wallet = new Wallet(userId, balance, "USD");
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(wallet)).thenReturn(wallet);

            boolean result = walletService.debit(userId, balance);

            assertThat(result).isTrue();
            assertThat(wallet.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
            verify(walletRepository).save(wallet);
        }

        @DisplayName("Should throw exception when wallet not found")
        @Test
        public void testDebitWalletNotFound() {
            UUID userId = UUID.randomUUID();
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> walletService.debit(userId, BigDecimal.valueOf(100)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Wallet not found");

            verify(walletRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Credit Tests")
    class CreditTests {

        @DisplayName("Should credit wallet successfully")
        @Test
        public void testCreditSuccess() {
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet(userId, BigDecimal.valueOf(1000), "USD");
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(wallet)).thenReturn(wallet);

            walletService.credit(userId, BigDecimal.valueOf(300));

            assertThat(wallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(1300));
            verify(walletRepository).findByUserIdForUpdate(userId);
            verify(walletRepository).save(wallet);
        }

        @DisplayName("Should credit large amounts")
        @Test
        public void testCreditLargeAmount() {
            UUID userId = UUID.randomUUID();
            Wallet wallet = new Wallet(userId, BigDecimal.valueOf(1000), "USD");
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.of(wallet));
            when(walletRepository.save(wallet)).thenReturn(wallet);

            walletService.credit(userId, BigDecimal.valueOf(999999));

            assertThat(wallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(1000999));
            verify(walletRepository).save(wallet);
        }

        @DisplayName("Should throw exception when wallet not found")
        @Test
        public void testCreditWalletNotFound() {
            UUID userId = UUID.randomUUID();
            when(walletRepository.findByUserIdForUpdate(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> walletService.credit(userId, BigDecimal.valueOf(100)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Wallet not found");

            verify(walletRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Atomic Transfer Tests")
    class AtomicTransferTests {

        @DisplayName("Should transfer successfully with sufficient balance")
        @Test
        public void testAtomicTransferSuccess() {
            UUID senderId = UUID.randomUUID();
            UUID receiverId = UUID.randomUUID();
            BigDecimal amount = BigDecimal.valueOf(500);

            Wallet senderWallet = new Wallet(senderId, BigDecimal.valueOf(1000), "USD");
            Wallet receiverWallet = new Wallet(receiverId, BigDecimal.valueOf(500), "USD");

            UUID firstId = senderId.compareTo(receiverId) < 0 ? senderId : receiverId;
            UUID secondId = senderId.compareTo(receiverId) < 0 ? receiverId : senderId;

            if (firstId.equals(senderId)) {
                when(walletRepository.findByUserIdForUpdate(senderId))
                        .thenReturn(Optional.of(senderWallet));
                when(walletRepository.findByUserIdForUpdate(receiverId))
                        .thenReturn(Optional.of(receiverWallet));
            } else {
                when(walletRepository.findByUserIdForUpdate(receiverId))
                        .thenReturn(Optional.of(receiverWallet));
                when(walletRepository.findByUserIdForUpdate(senderId))
                        .thenReturn(Optional.of(senderWallet));
            }

            when(walletRepository.save(senderWallet)).thenReturn(senderWallet);
            when(walletRepository.save(receiverWallet)).thenReturn(receiverWallet);

            boolean result = walletService.atomicTransfer(senderId, receiverId, amount);

            assertThat(result).isTrue();
            assertThat(senderWallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(500));
            assertThat(receiverWallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(1000));

            verify(walletRepository, times(2)).save(any(Wallet.class));
        }

        @DisplayName("Should reject transfer with insufficient balance")
        @Test
        public void testAtomicTransferInsufficientBalance() {
            UUID senderId = UUID.randomUUID();
            UUID receiverId = UUID.randomUUID();

            Wallet senderWallet = new Wallet(senderId, BigDecimal.valueOf(100), "USD");
            Wallet receiverWallet = new Wallet(receiverId, BigDecimal.valueOf(500), "USD");

            UUID firstId = senderId.compareTo(receiverId) < 0 ? senderId : receiverId;
            UUID secondId = senderId.compareTo(receiverId) < 0 ? receiverId : senderId;

            when(walletRepository.findByUserIdForUpdate(firstId))
                    .thenReturn(firstId.equals(senderId) ? Optional.of(senderWallet)
                                                          : Optional.of(receiverWallet));
            when(walletRepository.findByUserIdForUpdate(secondId))
                    .thenReturn(secondId.equals(senderId) ? Optional.of(senderWallet)
                                                          : Optional.of(receiverWallet));

            boolean result = walletService.atomicTransfer(senderId, receiverId,
                    BigDecimal.valueOf(500));

            assertThat(result).isFalse();
            assertThat(senderWallet.getBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
            verify(walletRepository, never()).save(any());
        }

        @DisplayName("Should throw exception when sender wallet not found")
        @Test
        public void testAtomicTransferSenderNotFound() {
            UUID senderId = UUID.randomUUID();
            UUID receiverId = UUID.randomUUID();

            when(walletRepository.findByUserIdForUpdate(any())).thenReturn(Optional.empty());

            assertThatThrownBy(
                    () -> walletService.atomicTransfer(senderId, receiverId, BigDecimal.valueOf(100)))
                    .isInstanceOf(IllegalStateException.class);

            verify(walletRepository, never()).save(any());
        }

        @DisplayName("Should reject self-transfer")
        @Test
        public void testAtomicTransferRejectsSelfTransfer() {
            UUID userId = UUID.randomUUID();

            assertThatThrownBy(
                    () -> walletService.atomicTransfer(userId, userId, BigDecimal.valueOf(100)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Sender and receiver must be different");

            verify(walletRepository, never()).findByUserIdForUpdate(any());
        }

        @DisplayName("Should reject non-positive transfer amount")
        @Test
        public void testAtomicTransferRejectsNonPositiveAmount() {
            UUID senderId = UUID.randomUUID();
            UUID receiverId = UUID.randomUUID();

            assertThatThrownBy(
                    () -> walletService.atomicTransfer(senderId, receiverId, BigDecimal.ZERO))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Amount must be positive");

            verify(walletRepository, never()).findByUserIdForUpdate(any());
        }
    }
}
