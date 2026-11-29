package com.sahildas.workflow.contracts.definition;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * A single step inside a published workflow version.
 *
 * @param key            identifier unique within the version, referenced by {@code next} and branches
 * @param config         type-specific configuration (see docs/architecture/step-types.md)
 * @param timeoutSeconds per-attempt timeout; only meaningful for HTTP and NOTIFICATION steps
 * @param next           key of the step that follows; {@code null} ends the run. For CONDITION
 *                       steps this is the "else" target.
 * @param branches       CONDITION steps only, evaluated in order
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StepDefinition(
        String key,
        String name,
        StepType type,
        JsonNode config,
        RetryPolicy retryPolicy,
        Integer timeoutSeconds,
        String next,
        List<Branch> branches
) {

    public StepDefinition {
        branches = branches == null ? List.of() : List.copyOf(branches);
    }

    public RetryPolicy effectiveRetryPolicy() {
        RetryPolicy defaults = RetryPolicy.defaultFor(type);
        return retryPolicy == null ? defaults : retryPolicy.withDefaults(defaults);
    }
}
