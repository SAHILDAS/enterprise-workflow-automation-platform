package com.sahildas.workflow.workflowservice.domain.enums;

import java.util.EnumSet;
import java.util.Set;

public enum WorkflowStatus {
    DRAFT,
    ACTIVE,
    INACTIVE,
    ARCHIVED;

    public Set<WorkflowStatus> allowedTransitions() {
        return switch (this) {
            case DRAFT -> EnumSet.of(ACTIVE, ARCHIVED);
            // ACTIVE -> ACTIVE switches the active version
            case ACTIVE -> EnumSet.of(ACTIVE, INACTIVE, ARCHIVED);
            case INACTIVE -> EnumSet.of(ACTIVE, ARCHIVED);
            case ARCHIVED -> EnumSet.noneOf(WorkflowStatus.class);
        };
    }

    public boolean canTransitionTo(WorkflowStatus target) {
        return allowedTransitions().contains(target);
    }
}
