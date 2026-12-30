package com.example.paymentservice.service;

import com.example.api.dto.TransactionEvent;
import com.example.paymentservice.model.OutboxEvent;
import com.example.paymentservice.model.OutboxEventStatus;
import com.example.paymentservice.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("OutboxEventPoller Unit Tests")
class OutboxEventPollerTest {

    @Mock
    private OutboxEventRepository outboxRepo;

    @Mock
    private KafkaTemplate<String, TransactionEvent> kafkaTemplate;

    private OutboxEventPoller poller;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void setUp() {
        poller = new OutboxEventPoller(outboxRepo, kafkaTemplate);
    }

    private OutboxEvent sampleOutboxEvent() throws Exception {
        UUID txnId = UUID.randomUUID();
        TransactionEvent payload = new TransactionEvent(
            txnId,
            UUID.randomUUID(),
            UUID.randomUUID(),
            BigDecimal.TEN,
            Instant.now(),
            "SUCCESS"
        );
        OutboxEvent event = new OutboxEvent(
            "TRANSACTION",
            txnId,
            "transaction.completed",
            objectMapper.writeValueAsString(payload)
        );
        event.setId(UUID.randomUUID());
        return event;
    }

    @Test
    @DisplayName("Should mark event as SENT only after Kafka acknowledges send")
    void marksAsSentAfterKafkaAck() throws Exception {
        OutboxEvent event = sampleOutboxEvent();
        when(outboxRepo.findPendingEventsForRetry(eq(OutboxEventStatus.PENDING), anyInt(), any(Pageable.class)))
            .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("transaction.completed"), any(TransactionEvent.class)))
            .thenReturn(CompletableFuture.completedFuture(null));

        poller.pollAndPublish();

        assertThat(event.getStatus()).isEqualTo(OutboxEventStatus.SENT);
        assertThat(event.getPublishedAt()).isNotNull();
        verify(outboxRepo).save(event);
    }

    @Test
    @DisplayName("Should keep status PENDING on transient Kafka failure before max retries")
    void keepsPendingOnTransientFailure() throws Exception {
        OutboxEvent event = sampleOutboxEvent();
        CompletableFuture<SendResult<String, TransactionEvent>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Broker unavailable"));

        when(outboxRepo.findPendingEventsForRetry(eq(OutboxEventStatus.PENDING), anyInt(), any(Pageable.class)))
            .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("transaction.completed"), any(TransactionEvent.class)))
            .thenReturn(failedFuture);

        poller.pollAndPublish();

        assertThat(event.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).contains("Broker unavailable");
        verify(outboxRepo).save(event);
    }

    @Test
    @DisplayName("Should not mark event as SENT when Kafka send times out")
    @SuppressWarnings("unchecked")
    void doesNotMarkAsSentOnTimeout() throws Exception {
        OutboxEvent event = sampleOutboxEvent();
        CompletableFuture<SendResult<String, TransactionEvent>> timedOutFuture = mock(CompletableFuture.class);
        when(timedOutFuture.get(anyLong(), any(TimeUnit.class)))
            .thenThrow(new TimeoutException("Timed out waiting for broker ack"));

        when(outboxRepo.findPendingEventsForRetry(eq(OutboxEventStatus.PENDING), anyInt(), any(Pageable.class)))
            .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("transaction.completed"), any(TransactionEvent.class)))
            .thenReturn(timedOutFuture);

        poller.pollAndPublish();

        assertThat(event.getStatus()).isEqualTo(OutboxEventStatus.PENDING);
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getRetryCount()).isEqualTo(1);
        verify(outboxRepo).save(event);
    }

    @Test
    @DisplayName("Should mark event as FAILED once max retries are exhausted")
    void marksAsFailedAtMaxRetries() throws Exception {
        OutboxEvent event = sampleOutboxEvent();
        event.setRetryCount(4);

        CompletableFuture<SendResult<String, TransactionEvent>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Broker unavailable"));

        when(outboxRepo.findPendingEventsForRetry(eq(OutboxEventStatus.PENDING), anyInt(), any(Pageable.class)))
            .thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("transaction.completed"), any(TransactionEvent.class)))
            .thenReturn(failedFuture);

        poller.pollAndPublish();

        assertThat(event.getRetryCount()).isEqualTo(5);
        assertThat(event.getStatus()).isEqualTo(OutboxEventStatus.FAILED);
        assertThat(event.getPublishedAt()).isNull();
        verify(outboxRepo).save(event);
    }
}
