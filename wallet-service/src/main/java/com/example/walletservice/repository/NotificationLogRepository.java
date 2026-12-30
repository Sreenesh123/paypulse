package com.example.walletservice.repository;

import com.example.walletservice.model.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {

    List<NotificationLog> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<NotificationLog> findByTransactionId(UUID transactionId);

    long countByTransactionStatus(String status);
}
