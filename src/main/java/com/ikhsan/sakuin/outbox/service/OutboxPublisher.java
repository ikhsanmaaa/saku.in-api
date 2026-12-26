package com.ikhsan.sakuin.outbox.service;

import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikhsan.sakuin.enumerate.OutboxStatus;
import com.ikhsan.sakuin.outbox.entity.OutboxEntity;
import com.ikhsan.sakuin.outbox.event.TransactionCompletedEvent;
import com.ikhsan.sakuin.outbox.event.TransactionReversedEvent;
import com.ikhsan.sakuin.outbox.repo.OutboxRepository;

@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository repository;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final TransactionTemplate requiresNewTemplate;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxPublisher(OutboxRepository repository,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock,
            PlatformTransactionManager transactionManager,
            @Value("${outbox.publisher.batch-size:50}") int batchSize,
            @Value("${outbox.publisher.max-attempts:5}") int maxAttempts) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.requiresNewTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${outbox.publisher.delay-ms:2000}")
    @Transactional
    public int publishPendingBatch() {
        List<OutboxEntity> batch = repository.findPendingBatchForUpdate(batchSize);
        int published = 0;

        for (OutboxEntity row : batch) {
            try {
                Object domainEvent = deserialize(row.getEventType(), row.getPayload());
                // Isolasi tiap listener di transaksi baru agar RuntimeException tidak menandai batch rollbackOnly
                requiresNewTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(domainEvent));
                row.setStatus(OutboxStatus.PUBLISHED);
                row.setPublishedAt(clock.instant());
                published++;
            } catch (Exception ex) {
                int attempts = row.getAttempts() + 1;
                row.setAttempts(attempts);
                if (attempts >= maxAttempts) {
                    row.setStatus(OutboxStatus.FAILED);
                    log.error("Outbox event {} gagal permanen setelah {} percobaan", row.getId(), attempts, ex);
                } else {
                    log.warn("Outbox event {} gagal publish (percobaan {}): {}", row.getId(), attempts, ex.getMessage());
                }
            }
        }
        return published;
    }

    private Object deserialize(String eventType, String payload) throws JsonProcessingException {
        return switch (eventType) {
            case "TransactionCompleted" -> objectMapper.readValue(payload, TransactionCompletedEvent.class);
            case "TransactionReversed" -> objectMapper.readValue(payload, TransactionReversedEvent.class);
            default -> throw new IllegalArgumentException("Event type outbox tidak dikenal: " + eventType);
        };
    }
}
