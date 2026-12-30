package com.example.paymentservice.controller;

import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.ResponseEntity;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import com.example.paymentservice.service.PaymentRateLimitingService;
import com.example.paymentservice.service.TransferService;
import com.example.paymentservice.dto.TransferResult;
import com.example.paymentservice.dto.TransferRequest;
import com.example.paymentservice.dto.TransferResponse;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final TransferService transferService;
    private final PaymentRateLimitingService rateLimitingService;

    @PostMapping("/transfer")
    public ResponseEntity<TransferResponse> transfer(
            @RequestBody @Valid TransferRequest request) {
        return rateLimitingService.executeWithPaymentTransferLimit(
            request.getSenderId().toString(),
            () -> {
                TransferResult result = transferService.transfer(
                    request.getSenderId(),
                    request.getReceiverId(),
                    request.getAmount(),
                    request.getClientTransactionId()
                );

                return ResponseEntity.ok(
                    new TransferResponse(
                        result.getTransactionId(),
                        result.getStatus().name()
                    )
                );
            }
        );
    }

    @PostMapping("/transfer-saga")
    public ResponseEntity<TransferResponse> transferWithSaga(
            @RequestBody @Valid TransferRequest request) {
        return rateLimitingService.executeWithPaymentTransferLimit(
            request.getSenderId().toString(),
            () -> {
                TransferResult result = transferService.transferWithSaga(
                    request.getSenderId(),
                    request.getReceiverId(),
                    request.getAmount(),
                    request.getClientTransactionId()
                );

                return ResponseEntity.ok(
                    new TransferResponse(
                        result.getTransactionId(),
                        result.getStatus().name()
                    )
                );
            }
        );
    }
}
