package com.sahildas.workflow.contracts.definition;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    private final RetryPolicy policy = new RetryPolicy(5, 1_000L, 2.0, 5_000L);

    @Test
    void delayGrowsExponentiallyAndIsCapped() {
        assertThat(policy.delayBeforeAttempt(2, 0.5)).isEqualTo(1_000L);
        assertThat(policy.delayBeforeAttempt(3, 0.5)).isEqualTo(2_000L);
        assertThat(policy.delayBeforeAttempt(4, 0.5)).isEqualTo(4_000L);
        assertThat(policy.delayBeforeAttempt(5, 0.5)).isEqualTo(5_000L);
    }

    @Test
    void jitterStaysWithinTwentyPercent() {
        assertThat(policy.delayBeforeAttempt(2, 0.0)).isEqualTo(800L);
        assertThat(policy.delayBeforeAttempt(2, 0.999)).isBetween(1_199L, 1_200L);
    }

    @Test
    void missingFieldsFallBackToTypeDefaults() {
        RetryPolicy partial = new RetryPolicy(7, null, null, null);
        RetryPolicy effective = partial.withDefaults(RetryPolicy.defaultFor(StepType.HTTP));
        assertThat(effective.maxAttempts()).isEqualTo(7);
        assertThat(effective.initialDelayMs()).isEqualTo(1_000L);
        assertThat(effective.multiplier()).isEqualTo(2.0);
    }

    @Test
    void nonRetryingStepTypesDefaultToSingleAttempt() {
        assertThat(RetryPolicy.defaultFor(StepType.APPROVAL).maxAttempts()).isEqualTo(1);
        assertThat(RetryPolicy.defaultFor(StepType.HTTP).maxAttempts()).isEqualTo(3);
    }
}
