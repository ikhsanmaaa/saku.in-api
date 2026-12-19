package com.ikhsan.sakuin.outbox.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikhsan.sakuin.enumerate.OutboxStatus;
import com.ikhsan.sakuin.outbox.entity.OutboxEntity;
import com.ikhsan.sakuin.outbox.repo.OutboxRepository;

@Service
public class OutboxService implements IOutbox {

    private final ObjectMapper objectMapper;
    private final OutboxRepository repository;
    private final Clock clock;

    public OutboxService(ObjectMapper objectMapper, OutboxRepository repository, Clock clock) {
        this.objectMapper = objectMapper;
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String aggregateType, UUID aggregateId, String eventType, Object payload) {
        OutboxEntity entity = new OutboxEntity();
        entity.setAggregateType(aggregateType);
        entity.setAggregateId(aggregateId);
        entity.setEventType(eventType);
        entity.setPayload(serialize(payload));
        entity.setStatus(OutboxStatus.PENDING);
        entity.setCreatedAt(clock.instant());
        repository.save(entity);
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Gagal serialisasi payload outbox", ex);
        }
    }

}
