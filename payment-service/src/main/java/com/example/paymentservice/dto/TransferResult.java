package com.example.paymentservice.dto;

import com.example.paymentservice.model.TransactionStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.UUID;

@Data
@AllArgsConstructor
public class TransferResult {
    private UUID transactionId;
    private TransactionStatus status;
}
