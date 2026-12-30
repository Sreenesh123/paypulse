package com.example.walletservice.consumer;

import com.example.api.dto.TransactionEvent;
import com.example.walletservice.model.NotificationLog;
import com.example.walletservice.repository.NotificationLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionEventConsumer {

    private final NotificationLogRepository notificationLogRepository;

    @KafkaListener(
        topics = "transaction.completed",
        groupId = "wallet-notification-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void consumeTransactionEvent(ConsumerRecord<String, TransactionEvent> record) {
        TransactionEvent event = record.value();

        log.info("Received transaction event: txnId={}, status={}, amount={}, partition={}, offset={}",
                event.getTransactionId(),
                event.getStatus(),
                event.getAmount(),
                record.partition(),
                record.offset());

        String kafkaMetadata = String.format("partition=%d, offset=%d",
                record.partition(), record.offset());

        try {
            NotificationLog senderNotification = new NotificationLog(
                    event.getTransactionId(),
                    event.getSenderId(),
                    "SENDER",
                    event.getStatus(),
                    event.getAmount(),
                    buildSenderMessage(event),
                    record.topic(),
                    kafkaMetadata
            );
            notificationLogRepository.save(senderNotification);

            NotificationLog receiverNotification = new NotificationLog(
                    event.getTransactionId(),
                    event.getReceiverId(),
                    "RECEIVER",
                    event.getStatus(),
                    event.getAmount(),
                    buildReceiverMessage(event),
                    record.topic(),
                    kafkaMetadata
            );
            notificationLogRepository.save(receiverNotification);

            log.info("Processed transaction event: txnId={}, created notifications for sender={} and receiver={}",
                    event.getTransactionId(),
                    event.getSenderId(),
                    event.getReceiverId());
        } catch (Exception e) {
            log.error("Failed to process transaction event: txnId={}, error={}",
                    event.getTransactionId(), e.getMessage(), e);
            throw new RuntimeException("Failed to process transaction event: " + e.getMessage(), e);
        }
    }

    private String buildSenderMessage(TransactionEvent event) {
        if ("SUCCESS".equals(event.getStatus())) {
            return String.format("Payment of %s sent successfully to user %s. Transaction ID: %s",
                    event.getAmount(), event.getReceiverId(), event.getTransactionId());
        }
        return String.format("Payment of %s to user %s failed. Transaction ID: %s",
                event.getAmount(), event.getReceiverId(), event.getTransactionId());
    }

    private String buildReceiverMessage(TransactionEvent event) {
        if ("SUCCESS".equals(event.getStatus())) {
            return String.format("You received a payment of %s from user %s. Transaction ID: %s",
                    event.getAmount(), event.getSenderId(), event.getTransactionId());
        }
        return String.format("An incoming payment of %s from user %s failed. Transaction ID: %s",
                event.getAmount(), event.getSenderId(), event.getTransactionId());
    }
}
