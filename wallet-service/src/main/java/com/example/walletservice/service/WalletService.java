package com.example.walletservice.service;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.api.dto.WalletResponse;
import com.example.walletservice.model.Wallet;
import com.example.walletservice.repository.WalletRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;

    @Transactional(readOnly = true)
    public WalletResponse getWallet(UUID userId) {
        Wallet wallet = walletRepository.findByUserId(userId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found for user: " + userId));

        return new WalletResponse(wallet.getUserId(), wallet.getBalance(), wallet.getCurrency());
    }

    @Transactional
    public WalletResponse createWallet(UUID userId, BigDecimal initialBalance, String currency) {
        if (initialBalance == null || initialBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Initial balance cannot be negative");
        }
        if (walletRepository.findByUserId(userId).isPresent()) {
            throw new IllegalStateException("Wallet already exists for user: " + userId);
        }

        Wallet wallet = new Wallet(userId, initialBalance, currency);
        wallet = walletRepository.save(wallet);

        return new WalletResponse(wallet.getUserId(), wallet.getBalance(), wallet.getCurrency());
    }

    @Transactional
    public boolean debit(UUID userId, BigDecimal amount) {
        requirePositiveAmount(amount);
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found"));

        if (wallet.getBalance().compareTo(amount) < 0) {
            return false;
        }

        wallet.setBalance(wallet.getBalance().subtract(amount));
        walletRepository.save(wallet);
        return true;
    }

    @Transactional
    public void credit(UUID userId, BigDecimal amount) {
        requirePositiveAmount(amount);
        Wallet wallet = walletRepository.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found"));

        wallet.setBalance(wallet.getBalance().add(amount));
        walletRepository.save(wallet);
    }

    @Transactional
    public boolean atomicTransfer(UUID senderId, UUID receiverId, BigDecimal amount) {
        requirePositiveAmount(amount);
        if (senderId.equals(receiverId)) {
            throw new IllegalArgumentException("Sender and receiver must be different");
        }

        // Acquire pessimistic write locks in deterministic UUID order to avoid circular waits.
        UUID firstLockId = senderId.compareTo(receiverId) < 0 ? senderId : receiverId;
        UUID secondLockId = senderId.compareTo(receiverId) < 0 ? receiverId : senderId;

        Wallet firstWallet = walletRepository.findByUserIdForUpdate(firstLockId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found: " + firstLockId));

        Wallet secondWallet = walletRepository.findByUserIdForUpdate(secondLockId)
                .orElseThrow(() -> new IllegalStateException("Wallet not found: " + secondLockId));

        Wallet senderWallet = senderId.equals(firstLockId) ? firstWallet : secondWallet;
        Wallet receiverWallet = senderId.equals(firstLockId) ? secondWallet : firstWallet;

        if (senderWallet.getBalance().compareTo(amount) < 0) {
            return false;
        }

        senderWallet.setBalance(senderWallet.getBalance().subtract(amount));
        receiverWallet.setBalance(receiverWallet.getBalance().add(amount));

        walletRepository.save(senderWallet);
        walletRepository.save(receiverWallet);

        return true;
    }

    private void requirePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }
}
