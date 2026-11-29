package com.sahildas.workflow.workflowservice.stats;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.contracts.events.ExecutionLifecycleEvent;
import com.sahildas.workflow.platform.messaging.IdempotencyGuard;
import com.sahildas.workflow.workflowservice.repository.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps each workflow's run statistics up to date from execution events. Best-effort: when
 * Kafka is off the numbers simply stay as they are.
 */
@Service
public class WorkflowStatsService {

    static final String CONSUMER = "workflow-service.stats";

    private static final Logger log = LoggerFactory.getLogger(WorkflowStatsService.class);

    private final WorkflowRepository workflows;
    private final IdempotencyGuard idempotency;
    private final ObjectMapper objectMapper;

    public WorkflowStatsService(WorkflowRepository workflows, IdempotencyGuard idempotency, ObjectMapper objectMapper) {
        this.workflows = workflows;
        this.idempotency = idempotency;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void apply(EventEnvelope envelope) {
        String type = envelope.eventType();
        boolean started = EventTypes.EXECUTION_STARTED.equals(type);
        if (!started && !EventTypes.EXECUTION_TERMINAL.contains(type)) {
            return;
        }
        if (!idempotency.firstDelivery(envelope.eventId(), CONSUMER)) {
            log.debug("Skipping duplicate event {}", envelope.eventId());
            return;
        }
        ExecutionLifecycleEvent event = objectMapper.convertValue(envelope.payload(), ExecutionLifecycleEvent.class);
        if (event.workflowId() == null) {
            throw new IllegalArgumentException("Execution event without workflowId: " + envelope.eventId());
        }
        java.time.Instant at = envelope.occurredAt() != null ? envelope.occurredAt() : java.time.Instant.now();
        if (started) {
            workflows.recordRunStarted(event.workflowId(), at);
        } else {
            boolean failed = !EventTypes.EXECUTION_COMPLETED.equals(type)
                    && !EventTypes.EXECUTION_CANCELLED.equals(type);
            workflows.recordRunFinished(event.workflowId(), event.status(), failed ? 1 : 0, at);
        }
    }
}
