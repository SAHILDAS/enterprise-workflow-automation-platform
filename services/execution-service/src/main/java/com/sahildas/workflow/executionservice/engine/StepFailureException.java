package com.sahildas.workflow.executionservice.engine;

/**
 * Thrown by step handlers for a failure with a clear cause. {@code retryable=false} means another
 * attempt cannot succeed (bad config, blocked URL, missing template value).
 */
public class StepFailureException extends RuntimeException {

    private final boolean retryable;

    public StepFailureException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public static StepFailureException permanent(String message) {
        return new StepFailureException(message, false);
    }

    public static StepFailureException transientFailure(String message) {
        return new StepFailureException(message, true);
    }

    public boolean isRetryable() {
        return retryable;
    }
}
