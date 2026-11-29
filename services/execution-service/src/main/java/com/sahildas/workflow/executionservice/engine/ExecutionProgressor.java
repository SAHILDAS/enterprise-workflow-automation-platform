package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.repository.WorkflowExecutionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The only place that moves a run from one state to the next. Every public method locks the
 * execution row first and then the step row, so the engine, approvals, cancellation and
 * maintenance never interleave on the same run.
 */
@Component
public class ExecutionProgressor {

    private static final Logger log = LoggerFactory.getLogger(ExecutionProgressor.class);
    private static final String ENGINE = "system:engine";

    private final WorkflowExecutionRepository executions;
    private final StepExecutionRepository steps;
    private final SnapshotReader snapshots;
    private final ExecutionTimeline timeline;
    private final Clock clock;

    public ExecutionProgressor(WorkflowExecutionRepository executions, StepExecutionRepository steps,
                               SnapshotReader snapshots, ExecutionTimeline timeline, Clock clock) {
        this.executions = executions;
        this.steps = steps;
        this.snapshots = snapshots;
        this.timeline = timeline;
        this.clock = clock;
    }

    /** Applies a handler's result, if {@code workerId} still holds the step's lease. */
    @Transactional
    public void applyResult(UUID executionId, UUID stepId, String workerId, StepResult result) {
        WorkflowExecution execution = executions.lockById(executionId).orElse(null);
        StepExecution step = steps.lockById(stepId).orElse(null);
        if (execution == null || step == null) {
            return;
        }
        if (!step.isLeasedBy(workerId)) {
            log.info("Discarding result for step {} of execution {}: lease no longer held by {} (status {})",
                    step.getStepKey(), executionId, workerId, step.getStatus());
            return;
        }
        Instant now = clock.instant();
        if (execution.getStatus().isTerminal()) {
            step.cancel(now);
            return;
        }
        StepDefinition definition = snapshots.step(execution, step.getStepKey());
        switch (result) {
            case StepResult.Success success -> completeStep(execution, step, definition, success, ENGINE, now);
            case StepResult.Failure failure -> failStep(execution, step, definition, failure.message(),
                    failure.retryable(), now);
            case StepResult.Waiting waiting -> park(execution, step, definition, waiting, now);
        }
    }

    /** Treats an expired lease (worker crashed or hung) as a retryable failure. */
    @Transactional
    public void recoverExpiredLease(UUID executionId, UUID stepId) {
        WorkflowExecution execution = executions.lockById(executionId).orElse(null);
        StepExecution step = steps.lockById(stepId).orElse(null);
        Instant now = clock.instant();
        if (execution == null || step == null || step.getStatus() != StepExecutionStatus.RUNNING
                || step.getLockedUntil() == null || step.getLockedUntil().isAfter(now)) {
            return;
        }
        if (execution.getStatus().isTerminal()) {
            step.cancel(now);
            return;
        }
        log.warn("Lease of step {} (execution {}) held by {} expired; rescheduling",
                step.getStepKey(), executionId, step.getLockedBy());
        failStep(execution, step, snapshots.step(execution, step.getStepKey()),
                "Worker " + step.getLockedBy() + " stopped responding before the step finished", true, now);
    }

    @Transactional
    public void timeOut(UUID executionId) {
        WorkflowExecution execution = executions.lockById(executionId).orElse(null);
        Instant now = clock.instant();
        if (execution == null || execution.getStatus().isTerminal()
                || execution.getDeadlineAt() == null || execution.getDeadlineAt().isAfter(now)) {
            return;
        }
        execution.timeOut(now);
        steps.findByExecutionIdOrderBySequenceAscCreatedAtAsc(executionId).forEach(s -> s.cancel(now));
        timeline.milestone(execution, execution.getCurrentStepKey(), EventTypes.EXECUTION_TIMED_OUT,
                execution.getErrorMessage(), ENGINE, now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void completeStep(WorkflowExecution execution, StepExecution step, StepDefinition definition,
                             StepResult.Success success, String actor, Instant now) {
        step.complete(success.output(), now);
        execution.recordStepResult(step.getStepKey(), step.getStatus().name(), success.output(), now);
        timeline.milestone(execution, step.getStepKey(), EventTypes.STEP_COMPLETED,
                "Step '" + definition.name() + "' completed", actor, now);

        String nextKey = success.routeOverride() ? success.nextStepKey() : definition.next();
        if (nextKey == null) {
            execution.complete(success.output(), now);
            timeline.milestone(execution, null, EventTypes.EXECUTION_COMPLETED, "Run completed", actor, now);
            return;
        }
        StepDefinition next = snapshots.step(execution, nextKey);
        steps.save(new StepExecution(execution, next, step.getSequence() + 1, now));
        execution.moveTo(nextKey, now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void failStep(WorkflowExecution execution, StepExecution step, StepDefinition definition,
                         String message, boolean retryable, Instant now) {
        RetryPolicy policy = definition.effectiveRetryPolicy();
        if (retryable && step.getStatus() == StepExecutionStatus.RUNNING && step.getAttempt() < policy.maxAttempts()) {
            int nextAttempt = step.getAttempt() + 1;
            Instant retryAt = now.plusMillis(policy.delayBeforeAttempt(nextAttempt, ThreadLocalRandom.current().nextDouble()));
            step.scheduleRetry(retryAt, message);
            execution.markRunning(now);
            timeline.note(execution, step.getStepKey(), "StepRetryScheduled",
                    "Attempt " + (nextAttempt - 1) + " of " + policy.maxAttempts() + " failed: " + message
                            + ". Retrying at " + retryAt, null, ENGINE, now);
            return;
        }
        step.fail(message, now);
        execution.recordStepResult(step.getStepKey(), step.getStatus().name(), null, now);
        timeline.milestone(execution, step.getStepKey(), EventTypes.STEP_FAILED, message, ENGINE, now);
        execution.fail("Step '" + definition.name() + "' failed: " + message, now);
        timeline.milestone(execution, step.getStepKey(), EventTypes.EXECUTION_FAILED, execution.getErrorMessage(),
                ENGINE, now);
    }

    private void park(WorkflowExecution execution, StepExecution step, StepDefinition definition,
                      StepResult.Waiting waiting, Instant now) {
        boolean firstTime = step.getWaitUntil() == null;
        step.await(waiting.until(), waiting.approval(), waiting.approval() ? assignees(definition.config()) : null);
        execution.markWaiting(now);
        if (!firstTime) {
            return;
        }
        if (waiting.approval()) {
            timeline.milestone(execution, step.getStepKey(), EventTypes.APPROVAL_REQUESTED,
                    "Waiting for approval: " + definition.name()
                            + (waiting.until() == null ? "" : " (expires " + waiting.until() + ")"), ENGINE, now);
        } else {
            timeline.note(execution, step.getStepKey(), "StepWaiting",
                    "Sleeping until " + waiting.until(), null, ENGINE, now);
        }
    }

    private static String[] assignees(JsonNode config) {
        if (config == null || !config.has("assignees") || !config.get("assignees").isArray()) {
            return new String[0];
        }
        String[] result = new String[config.get("assignees").size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = config.get("assignees").get(i).asText();
        }
        return result;
    }

    public static boolean isApproval(StepDefinition definition) {
        return definition.type() == StepType.APPROVAL;
    }

    Optional<StepExecution> findStep(UUID stepId) {
        return steps.findById(stepId);
    }
}
