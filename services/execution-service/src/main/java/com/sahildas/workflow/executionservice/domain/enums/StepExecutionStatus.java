package com.sahildas.workflow.executionservice.domain.enums;

import java.util.EnumSet;
import java.util.Set;

public enum StepExecutionStatus {
    /** Due to run at next_run_at. */
    SCHEDULED,
    /** Claimed by a worker that holds the lease. */
    RUNNING,
    /** A DELAY step sleeping until next_run_at. */
    WAITING,
    /** An APPROVAL step waiting for a decision (next_run_at = expiry, if any). */
    WAITING_APPROVAL,
    /** Failed an attempt; runs again at next_run_at. */
    RETRY_SCHEDULED,
    COMPLETED,
    FAILED,
    SKIPPED,
    CANCELLED;

    /** States the scheduler picks up once next_run_at has passed. */
    public static final Set<StepExecutionStatus> CLAIMABLE = EnumSet.of(SCHEDULED, RETRY_SCHEDULED, WAITING, WAITING_APPROVAL);

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == SKIPPED || this == CANCELLED;
    }
}
