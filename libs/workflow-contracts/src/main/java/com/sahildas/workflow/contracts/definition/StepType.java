package com.sahildas.workflow.contracts.definition;

/**
 * The kinds of step the execution engine knows how to run.
 */
public enum StepType {

    /** Outbound HTTP request. Output is the response status and body. */
    HTTP,

    /** Pause the run for a fixed ISO-8601 duration. */
    DELAY,

    /** Pause the run until a person approves or rejects it. */
    APPROVAL,

    /** Send a message to a log or webhook channel. */
    NOTIFICATION,

    /** Choose the next step by evaluating expressions over the run context. */
    CONDITION
}
