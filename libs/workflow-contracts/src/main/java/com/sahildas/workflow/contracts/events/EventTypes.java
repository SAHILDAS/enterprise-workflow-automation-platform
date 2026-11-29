package com.sahildas.workflow.contracts.events;

import java.util.Set;

public final class EventTypes {

    // Workflow lifecycle (payload: WorkflowLifecycleEvent)
    public static final String WORKFLOW_CREATED = "WorkflowCreated";
    public static final String WORKFLOW_VERSION_PUBLISHED = "WorkflowVersionPublished";
    public static final String WORKFLOW_ACTIVATED = "WorkflowActivated";
    public static final String WORKFLOW_DEACTIVATED = "WorkflowDeactivated";
    public static final String WORKFLOW_ARCHIVED = "WorkflowArchived";

    // Execution lifecycle (payload: ExecutionLifecycleEvent)
    public static final String EXECUTION_STARTED = "ExecutionStarted";
    public static final String EXECUTION_COMPLETED = "ExecutionCompleted";
    public static final String EXECUTION_FAILED = "ExecutionFailed";
    public static final String EXECUTION_CANCELLED = "ExecutionCancelled";
    public static final String EXECUTION_TIMED_OUT = "ExecutionTimedOut";
    public static final String STEP_COMPLETED = "StepCompleted";
    public static final String STEP_FAILED = "StepFailed";
    public static final String APPROVAL_REQUESTED = "ApprovalRequested";

    /** Execution events that end a run. */
    public static final Set<String> EXECUTION_TERMINAL = Set.of(
            EXECUTION_COMPLETED, EXECUTION_FAILED, EXECUTION_CANCELLED, EXECUTION_TIMED_OUT);

    private EventTypes() {
    }
}
