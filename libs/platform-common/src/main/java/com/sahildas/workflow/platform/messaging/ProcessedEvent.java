package com.sahildas.workflow.platform.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** Remembers which events a consumer has already handled, for exactly-once side effects. */
@Entity
@Table(name = "processed_events")
public class ProcessedEvent {

    @EmbeddedId
    private Key id;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedEvent() {
    }

    public Key getId() {
        return id;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    @Embeddable
    public record Key(
            @Column(name = "event_id", nullable = false) UUID eventId,
            @Column(name = "consumer", nullable = false, length = 100) String consumer
    ) implements Serializable {
    }
}
