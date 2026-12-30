package com.example.walletservice.controller;

import com.example.walletservice.model.NotificationLog;
import com.example.walletservice.repository.NotificationLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationLogRepository notificationLogRepository;

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<NotificationLog>> getByUser(@PathVariable UUID userId) {
        List<NotificationLog> notifications = notificationLogRepository
                .findByUserIdOrderByCreatedAtDesc(userId);
        return ResponseEntity.ok(notifications);
    }

    @GetMapping("/transaction/{transactionId}")
    public ResponseEntity<List<NotificationLog>> getByTransaction(@PathVariable UUID transactionId) {
        List<NotificationLog> notifications = notificationLogRepository
                .findByTransactionId(transactionId);
        return ResponseEntity.ok(notifications);
    }

    @GetMapping
    public ResponseEntity<List<NotificationLog>> getAll() {
        return ResponseEntity.ok(notificationLogRepository.findAll());
    }
}
