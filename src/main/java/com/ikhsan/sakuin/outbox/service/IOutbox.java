package com.ikhsan.sakuin.outbox.service;

import java.util.UUID;

public interface IOutbox {

    public void append(String aggregateType, UUID aggregateId, String eventType, Object payload);
}
