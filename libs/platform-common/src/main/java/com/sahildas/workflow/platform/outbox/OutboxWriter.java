package com.sahildas.workflow.platform.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Records an event for later publication. Must be called inside the transaction that makes the
 * business change ({@link Propagation#MANDATORY} enforces this).
 */
public class OutboxWriter {

    public static final int SCHEMA_VERSION = 1;

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String source;

    public OutboxWriter(OutboxRepository repository, ObjectMapper objectMapper, Clock clock,
                        @Value("${spring.application.name}") String source) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.source = source;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID append(String topic, String aggregateType, Object aggregateId, String eventType, Object payload) {
        UUID eventId = UUID.randomUUID();
        Instant now = clock.instant();
        EventEnvelope envelope = new EventEnvelope(
                eventId, eventType, SCHEMA_VERSION, aggregateType, aggregateId.toString(), now,
                objectMapper.valueToTree(payload));
        repository.save(new OutboxEvent(eventId, source, topic, aggregateType, aggregateId.toString(),
                eventType, objectMapper.valueToTree(envelope), now));
        return eventId;
    }
}
