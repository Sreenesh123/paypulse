package com.example.walletservice.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_log", indexes = {
    @Index(name = "idx_notification_txn_id", columnList = "transactionId"),
    @Index(name = "idx_notification_user", columnList = "userId"),
    @Index(name = "idx_notification_created", columnList = "createdAt")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID transactionId;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 20)
    private String userRole;

    @Column(nullable = false, length = 20)
    private String transactionStatus;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(nullable = false, length = 100)
    private String sourceTopic;

    @Column(length = 50)
    private String kafkaMetadata;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public NotificationLog(UUID transactionId, UUID userId, String userRole,
                           String transactionStatus, BigDecimal amount,
                           String message, String sourceTopic, String kafkaMetadata) {
        this.transactionId = transactionId;
        this.userId = userId;
        this.userRole = userRole;
        this.transactionStatus = transactionStatus;
        this.amount = amount;
        this.message = message;
        this.sourceTopic = sourceTopic;
        this.kafkaMetadata = kafkaMetadata;
        this.createdAt = Instant.now();
    }
}
