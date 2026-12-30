package com.example.paymentservice.dto.factory;

import com.example.api.dto.TransactionEvent;
import com.example.paymentservice.model.Transaction;

public class TransactionEventFactory {

    public static TransactionEvent from(Transaction txn) {
        return new TransactionEvent(
                txn.getId(),
                txn.getSenderId(),
                txn.getReceiverId(),
                txn.getAmount(),
                txn.getCreatedAt(),
                txn.getStatus().name()
        );
    }
}
