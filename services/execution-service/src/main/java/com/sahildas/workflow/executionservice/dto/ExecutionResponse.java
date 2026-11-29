package com.sahildas.workflow.executionservice.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;

import java.time.Instant;
import java.util.UUID;

/** @param legacy true for runs recorded before the engine existed (no definition, cannot be retried) */
public record ExecutionResponse(
        UUID id,
        UUID workflowId,
        String workflowName,
        Integer versionNumber,
        ExecutionStatus status,
        String currentStepKey,
        String initiatedBy,
        String trigger,
        JsonNode input,
        JsonNode output,
        String errorMessage,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        Instant deadlineAt,
        boolean legacy,
        Long version
) {
}
