package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

public sealed interface StepResult {

    /**
     * @param routeOverride when {@code true}, continue at {@code nextStepKey} (null = end the run)
     *                      instead of the step's configured {@code next}
     */
    record Success(JsonNode output, boolean routeOverride, String nextStepKey) implements StepResult {

        public static Success of(JsonNode output) {
            return new Success(output, false, null);
        }

        public static Success routeTo(JsonNode output, String nextStepKey) {
            return new Success(output, true, nextStepKey);
        }
    }

    record Failure(String message, boolean retryable) implements StepResult {
    }

    /** Pause until {@code until} (null = until an approval decision). */
    record Waiting(Instant until, boolean approval) implements StepResult {
    }
}
