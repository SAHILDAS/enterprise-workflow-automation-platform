package com.sahildas.workflow.contracts.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ExecutionLifecycleEvent(
        UUID executionId,
        UUID workflowId,
        Integer versionNumber,
        String status,
        String stepKey,
        String message
) {
}
