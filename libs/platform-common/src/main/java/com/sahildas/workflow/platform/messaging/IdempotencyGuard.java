package com.sahildas.workflow.platform.messaging;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/**
 * Call inside the transaction that applies an event's side effects. If the transaction rolls
 * back the marker goes with it, so a failed event is retried rather than lost.
 */
public class IdempotencyGuard {

    private final ProcessedEventRepository repository;
    private final Clock clock;

    public IdempotencyGuard(ProcessedEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstDelivery(UUID eventId, String consumer) {
        return repository.markProcessed(eventId, consumer, clock.instant()) == 1;
    }
}
