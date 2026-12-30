package com.example.api.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import com.example.api.dto.AtomicTransferRequest;
import com.example.api.dto.WalletBalanceRequest;

@FeignClient(name = "wallet-service")
public interface WalletClient {

    @PostMapping("/api/wallets/debit")
    Boolean debit(@RequestBody WalletBalanceRequest request);

    @PostMapping("/api/wallets/credit")
    void credit(@RequestBody WalletBalanceRequest request);

    @PostMapping("/api/wallets/atomic-transfer")
    Boolean atomicTransfer(@RequestBody AtomicTransferRequest request);
}
