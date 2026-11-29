package com.sahildas.workflow.executionservice.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

/**
 * @param version published version to run; defaults to the workflow's active version
 * @param input   JSON object available to steps as {@code {{input.*}}}
 */
public record StartExecutionRequest(
        @NotNull UUID workflowId,
        @Positive Integer version,
        JsonNode input
) {
}
