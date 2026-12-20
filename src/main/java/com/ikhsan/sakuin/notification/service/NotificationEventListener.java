package com.ikhsan.sakuin.notification.service;

import java.time.Clock;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.ikhsan.sakuin.notification.entity.NotificationEntity;
import com.ikhsan.sakuin.notification.repo.NotificationRepository;
import com.ikhsan.sakuin.outbox.event.TransactionCompletedEvent;
import com.ikhsan.sakuin.outbox.event.TransactionReversedEvent;

@Component
public class NotificationEventListener {

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationEventListener(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @EventListener
    @Transactional
    public void onTransactionCompleted(TransactionCompletedEvent event) {
        if (event == null || event.eventId() == null || event.receiverUserId() == null) {
            return;
        }
        if (repository.existsBySourceEventId(event.eventId())) {
            return;
        }

        NotificationEntity entity = new NotificationEntity();
        entity.setUserId(event.receiverUserId());
        entity.setSourceEventId(event.eventId());
        entity.setType(event.type());
        entity.setMessage("Anda menerima " + event.type() + " sebesar " + event.amount());
        entity.setCreatedAt(event.occurredAt() != null ? event.occurredAt() : clock.instant());
        repository.save(entity);
    }

    @EventListener
    @Transactional
    public void onTransactionReversed(TransactionReversedEvent event) {
        if (event == null || event.eventId() == null || event.targetUserId() == null) {
            return;
        }
        if (repository.existsBySourceEventId(event.eventId())) {
            return;
        }

        NotificationEntity entity = new NotificationEntity();
        entity.setUserId(event.targetUserId());
        entity.setSourceEventId(event.eventId());
        entity.setType("REVERSAL");
        entity.setMessage("Transaksi " + event.type() + " sebesar " + event.amount() + " telah di-reverse: " + event.reason());
        entity.setCreatedAt(event.occurredAt() != null ? event.occurredAt() : clock.instant());
        repository.save(entity);
    }
}
