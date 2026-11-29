package com.sahildas.workflow.contracts.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkflowLifecycleEvent(
        UUID workflowId,
        String workflowName,
        String status,
        Integer versionNumber,
        String actor
) {
}
