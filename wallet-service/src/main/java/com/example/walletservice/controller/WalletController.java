package com.example.walletservice.controller;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.api.dto.AtomicTransferRequest;
import com.example.api.dto.WalletBalanceRequest;
import com.example.api.dto.WalletResponse;
import com.example.walletservice.service.RateLimitingService;
import com.example.walletservice.service.WalletService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/wallets")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;
    private final RateLimitingService rateLimitingService;

    @GetMapping("/{userId}")
    public ResponseEntity<WalletResponse> getWallet(@PathVariable UUID userId) {
        return rateLimitingService.executeWithGetBalanceLimit(
            userId.toString(),
            () -> ResponseEntity.ok(walletService.getWallet(userId))
        );
    }

    @PostMapping
    public ResponseEntity<WalletResponse> createWallet(
            @RequestParam UUID userId,
            @RequestParam(defaultValue = "0.0") BigDecimal initialBalance,
            @RequestParam(defaultValue = "USD") String currency) {
        return rateLimitingService.executeWithBalanceModificationLimit(
            userId.toString(),
            () -> ResponseEntity.ok(
                walletService.createWallet(userId, initialBalance, currency)
            )
        );
    }

    @PostMapping("/debit")
    public ResponseEntity<Boolean> debit(@RequestBody @Valid WalletBalanceRequest request) {
        return rateLimitingService.executeWithBalanceModificationLimit(
            request.getUserId().toString(),
            () -> {
                boolean success = walletService.debit(request.getUserId(), request.getAmount());
                return ResponseEntity.ok(success);
            }
        );
    }

    @PostMapping("/credit")
    public ResponseEntity<Void> credit(@RequestBody @Valid WalletBalanceRequest request) {
        return rateLimitingService.executeWithBalanceModificationLimit(
            request.getUserId().toString(),
            () -> {
                walletService.credit(request.getUserId(), request.getAmount());
                return ResponseEntity.ok().build();
            }
        );
    }

    @PostMapping("/atomic-transfer")
    public ResponseEntity<Boolean> atomicTransfer(@RequestBody @Valid AtomicTransferRequest request) {
        return rateLimitingService.executeWithTransferLimit(
            request.getSenderId().toString(),
            () -> {
                boolean success = walletService.atomicTransfer(
                    request.getSenderId(),
                    request.getReceiverId(),
                    request.getAmount()
                );
                return ResponseEntity.ok(success);
            }
        );
    }
}
