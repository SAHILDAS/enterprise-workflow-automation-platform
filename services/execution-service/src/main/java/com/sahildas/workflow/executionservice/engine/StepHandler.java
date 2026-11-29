package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.contracts.definition.StepType;

/**
 * Runs one attempt of one step type. Called outside any database transaction; must not touch
 * the database. Throw {@link StepFailureException} for failures with a known cause; any other
 * exception counts as a retryable failure.
 */
public interface StepHandler {

    StepType type();

    StepResult execute(StepContext context);
}
