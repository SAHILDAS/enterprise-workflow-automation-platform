package com.sahildas.workflow.contracts.definition;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Exponential-backoff retry policy for a single step.
 *
 * @param maxAttempts    total attempts including the first one (1 = no retries)
 * @param initialDelayMs delay before the second attempt
 * @param multiplier     factor applied to the delay after each attempt
 * @param maxDelayMs     upper bound for any single delay
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RetryPolicy(
        Integer maxAttempts,
        Long initialDelayMs,
        Double multiplier,
        Long maxDelayMs
) {

    public static final int MAX_ATTEMPTS_LIMIT = 10;
    public static final long MAX_DELAY_LIMIT_MS = 3_600_000L;

    public static RetryPolicy none() {
        return new RetryPolicy(1, 0L, 1.0, 0L);
    }

    public static RetryPolicy defaultFor(StepType type) {
        return switch (type) {
            case HTTP, NOTIFICATION -> new RetryPolicy(3, 1_000L, 2.0, 60_000L);
            default -> none();
        };
    }

    /** Returns a copy where every missing field is taken from {@code fallback}. */
    public RetryPolicy withDefaults(RetryPolicy fallback) {
        return new RetryPolicy(
                maxAttempts != null ? maxAttempts : fallback.maxAttempts(),
                initialDelayMs != null ? initialDelayMs : fallback.initialDelayMs(),
                multiplier != null ? multiplier : fallback.multiplier(),
                maxDelayMs != null ? maxDelayMs : fallback.maxDelayMs()
        );
    }

    /**
     * Delay before attempt {@code nextAttempt} (2 for the first retry).
     *
     * @param jitterFraction random value in [0, 1); 0.5 means no jitter. Applied as +/-20%.
     */
    public long delayBeforeAttempt(int nextAttempt, double jitterFraction) {
        int retryIndex = Math.max(0, nextAttempt - 2);
        double base = initialDelayMs * Math.pow(multiplier, retryIndex);
        double capped = Math.min(base, maxDelayMs);
        double jitter = 1.0 + (jitterFraction - 0.5) * 0.4;
        return Math.max(0L, Math.round(capped * jitter));
    }
}
