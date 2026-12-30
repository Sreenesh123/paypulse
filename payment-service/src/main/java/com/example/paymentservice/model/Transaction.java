package com.example.paymentservice.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

@Entity
@Table(
    name = "transactions",
    uniqueConstraints = @UniqueConstraint(columnNames = "clientTransactionId")
)
@Data
public class Transaction {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false)
    private UUID senderId;

    @Column(nullable = false)
    private UUID receiverId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private TransactionStatus status;

    @Column(nullable = false, updatable = false)
    private UUID clientTransactionId;

    @Column(nullable = false)
    private Instant createdAt;

    protected Transaction() {}

    public Transaction(UUID senderId, UUID receiverId,
                       BigDecimal amount, UUID clientTransactionId) {
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.amount = amount;
        this.clientTransactionId = clientTransactionId;
        this.status = TransactionStatus.PENDING;
        this.createdAt = Instant.now();
    }
}
