package com.example.paymentservice.service;

import com.example.api.dto.TransactionEvent;
import com.example.paymentservice.model.OutboxEvent;
import com.example.paymentservice.model.OutboxEventStatus;
import com.example.paymentservice.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxEventPoller {

    private static final int MAX_RETRIES = 5;
    private static final int BATCH_SIZE = 100;
    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final OutboxEventRepository outboxRepo;
    private final KafkaTemplate<String, TransactionEvent> kafkaTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Scheduled(fixedDelay = 1000)
    public void pollAndPublish() {
        try {
            List<OutboxEvent> pendingEvents = outboxRepo.findPendingEventsForRetry(
                OutboxEventStatus.PENDING,
                MAX_RETRIES,
                PageRequest.of(0, BATCH_SIZE)
            );

            if (pendingEvents.isEmpty()) {
                return;
            }

            log.info("Found {} pending outbox events to publish", pendingEvents.size());

            int successCount = 0;
            int failCount = 0;

            for (OutboxEvent event : pendingEvents) {
                try {
                    publishEvent(event);
                    event.markAsSent();
                    outboxRepo.save(event);
                    successCount++;
                } catch (Exception e) {
                    log.error("Failed to publish outbox event {}: {}", event.getId(), e.getMessage(), e);
                    event.recordFailure(e.getMessage(), MAX_RETRIES);
                    outboxRepo.save(event);
                    failCount++;

                    if (event.getRetryCount() >= MAX_RETRIES) {
                        log.error(
                            "Outbox event {} exceeded max retries ({}). Marked as FAILED.",
                            event.getId(), MAX_RETRIES
                        );
                    }
                }
            }

            if (successCount > 0 || failCount > 0) {
                log.info("Outbox polling complete: {} succeeded, {} failed", successCount, failCount);
            }
        } catch (Exception e) {
            log.error("Error in outbox polling job: {}", e.getMessage(), e);
        }
    }

    private void publishEvent(OutboxEvent outboxEvent) throws Exception {
        TransactionEvent event = objectMapper.readValue(
            outboxEvent.getPayload(),
            TransactionEvent.class
        );

        log.debug("Publishing outbox event {} to Kafka topic: {}", outboxEvent.getId(), outboxEvent.getEventType());
        try {
            kafkaTemplate.send(outboxEvent.getEventType(), event)
                .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            log.debug("Successfully sent event {} to Kafka", outboxEvent.getId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    @Scheduled(cron = "0 0 2 * * ?")
    @Transactional
    public void cleanupOldEvents() {
        try {
            LocalDateTime cutoffTime = LocalDateTime.now().minusDays(7);
            List<OutboxEvent> oldEvents = outboxRepo
                .findByStatusAndPublishedAtBefore(OutboxEventStatus.SENT, cutoffTime);

            if (!oldEvents.isEmpty()) {
                outboxRepo.deleteAll(oldEvents);
                log.info("Cleaned up {} old outbox events (older than 7 days)", oldEvents.size());
            }
        } catch (Exception e) {
            log.error("Error cleaning up old outbox events: {}", e.getMessage(), e);
        }
    }

    public OutboxMetrics getMetrics() {
        long pending = outboxRepo.countByStatus(OutboxEventStatus.PENDING);
        long failed = outboxRepo.countByStatus(OutboxEventStatus.FAILED);
        long sent = outboxRepo.countByStatus(OutboxEventStatus.SENT);

        return new OutboxMetrics(pending, failed, sent);
    }

    public record OutboxMetrics(long pending, long failed, long sent) {}
}
