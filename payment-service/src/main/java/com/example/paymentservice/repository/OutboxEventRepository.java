package com.example.paymentservice.repository;

import com.example.paymentservice.model.OutboxEvent;
import com.example.paymentservice.model.OutboxEventStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    List<OutboxEvent> findByStatusOrderByCreatedAtAsc(OutboxEventStatus status);

    @Query("SELECT e FROM OutboxEvent e WHERE e.status = :status AND e.retryCount < :maxRetries ORDER BY e.createdAt ASC")
    List<OutboxEvent> findPendingEventsForRetry(OutboxEventStatus status, int maxRetries, Pageable pageable);

    List<OutboxEvent> findByStatusAndPublishedAtBefore(OutboxEventStatus status, LocalDateTime before);

    long countByStatus(OutboxEventStatus status);
}
