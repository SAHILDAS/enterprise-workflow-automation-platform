package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.events.ExecutionLifecycleEvent;
import com.sahildas.workflow.contracts.events.Topics;
import com.sahildas.workflow.executionservice.domain.ExecutionEvent;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.repository.ExecutionEventRepository;
import com.sahildas.workflow.platform.outbox.OutboxWriter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Records what happened to a run: an audit row for the timeline API, a metric, and (for
 * lifecycle milestones) an outbox event for other services. Call inside the state-change transaction.
 */
@Component
public class ExecutionTimeline {

    private final ExecutionEventRepository events;
    private final OutboxWriter outbox;
    private final MeterRegistry meters;

    public ExecutionTimeline(ExecutionEventRepository events, OutboxWriter outbox, MeterRegistry meters) {
        this.events = events;
        this.outbox = outbox;
        this.meters = meters;
    }

    /** Timeline entry only. */
    public void note(WorkflowExecution execution, String stepKey, String type, String message, JsonNode details,
                     String actor, Instant at) {
        events.save(new ExecutionEvent(execution.getId(), stepKey, type, message, details, actor, at));
    }

    /** Timeline entry plus a published lifecycle event and a counter. */
    public void milestone(WorkflowExecution execution, String stepKey, String eventType, String message,
                          String actor, Instant at) {
        note(execution, stepKey, eventType, message, null, actor, at);
        outbox.append(Topics.EXECUTION_LIFECYCLE, "WorkflowExecution", execution.getId(), eventType,
                new ExecutionLifecycleEvent(execution.getId(), execution.getWorkflowId(), execution.getVersionNumber(),
                        execution.getStatus().name(), stepKey, message));
        meters.counter("workflow.engine.events", "type", eventType).increment();
    }
}
