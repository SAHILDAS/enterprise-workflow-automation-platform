package com.sahildas.workflow.workflowservice.service;

import com.sahildas.workflow.contracts.events.Topics;
import com.sahildas.workflow.contracts.events.WorkflowLifecycleEvent;
import com.sahildas.workflow.platform.outbox.OutboxWriter;
import com.sahildas.workflow.workflowservice.domain.Workflow;
import org.springframework.stereotype.Component;

/** Records workflow lifecycle events in the outbox (same transaction as the change). */
@Component
public class WorkflowEvents {

    private final OutboxWriter outbox;

    public WorkflowEvents(OutboxWriter outbox) {
        this.outbox = outbox;
    }

    public void emit(String eventType, Workflow workflow, Integer versionNumber, String actor) {
        outbox.append(Topics.WORKFLOW_LIFECYCLE, "Workflow", workflow.getId(), eventType,
                new WorkflowLifecycleEvent(workflow.getId(), workflow.getName(), workflow.getStatus().name(),
                        versionNumber, actor));
    }
}
