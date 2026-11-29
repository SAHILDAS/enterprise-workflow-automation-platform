package com.sahildas.workflow.executionservice.domain.enums;

public enum ExecutionStatus {
    /** Created by the pre-engine API; never scheduled. */
    PENDING,
    /** A step is scheduled or running. */
    RUNNING,
    /** Paused on a DELAY or APPROVAL step. */
    WAITING,
    COMPLETED,
    FAILED,
    CANCELLED,
    TIMED_OUT;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == CANCELLED || this == TIMED_OUT;
    }
}
