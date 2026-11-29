package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.StepDefinition;

import java.time.Instant;
import java.util.UUID;

/**
 * @param runContext {@code {input, steps, execution}} document for templates and conditions
 * @param waitUntil  deadline set when this step last returned {@link StepResult.Waiting}; null on first run
 */
public record StepContext(
        UUID executionId,
        UUID workflowId,
        StepDefinition step,
        int attempt,
        JsonNode runContext,
        Instant waitUntil,
        Instant now
) {

    public JsonNode config() {
        return step.config();
    }

    public boolean isResumed() {
        return waitUntil != null;
    }

    public String idempotencyKey() {
        return executionId + ":" + step.key() + ":" + attempt;
    }
}
