package com.sahildas.workflow.executionservice.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StepExecutionResponse(
        UUID id,
        String stepKey,
        String stepName,
        String stepType,
        int sequence,
        StepExecutionStatus status,
        int attempt,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        Instant nextRunAt,
        JsonNode output,
        String errorMessage,
        Approval approval
) {

    public record Approval(List<String> assignees, String decision, String decidedBy, String comment,
                           Instant decidedAt, Instant expiresAt) {
    }
}
