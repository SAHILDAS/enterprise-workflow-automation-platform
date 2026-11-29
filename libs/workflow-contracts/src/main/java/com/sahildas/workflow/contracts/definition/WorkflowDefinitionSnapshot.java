package com.sahildas.workflow.contracts.definition;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable copy of a published workflow version. The execution service stores it on every run,
 * so a run keeps the definition it started with even if a newer version is published later.
 * The first step in {@link #steps()} is the entry point.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkflowDefinitionSnapshot(
        UUID workflowId,
        String workflowName,
        UUID versionId,
        int versionNumber,
        List<StepDefinition> steps
) {

    public WorkflowDefinitionSnapshot {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    public Optional<StepDefinition> step(String key) {
        return steps.stream().filter(s -> s.key().equals(key)).findFirst();
    }

    public StepDefinition firstStep() {
        if (steps.isEmpty()) {
            throw new IllegalStateException("Workflow definition has no steps");
        }
        return steps.getFirst();
    }
}
