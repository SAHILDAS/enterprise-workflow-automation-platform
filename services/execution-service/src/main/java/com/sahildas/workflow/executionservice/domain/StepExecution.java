package com.sahildas.workflow.executionservice.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus;
import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * One visit of a run to a step. A step that is retried after the run failed gets a new row, so
 * the full history stays visible; automatic retries reuse the row and bump {@code attempt}.
 */
@Entity
@Table(name = "step_executions")
public class StepExecution {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_execution_id", nullable = false, updatable = false)
    private WorkflowExecution workflowExecution;

    @Column(name = "workflow_execution_id", insertable = false, updatable = false)
    private UUID executionId;

    @Column(name = "step_key", length = 64, updatable = false)
    private String stepKey;

    @Column(name = "step_name", nullable = false, length = 200, updatable = false)
    private String stepName;

    @Column(name = "step_type", nullable = false, length = 50, updatable = false)
    private String stepType;

    @Column(nullable = false, updatable = false)
    private Integer sequence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StepExecutionStatus status;

    @Column(nullable = false)
    private int attempt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    /** Deadline a DELAY/APPROVAL step is waiting for; {@code null} until it first runs. */
    @Column(name = "wait_until")
    private Instant waitUntil;

    @Column(name = "locked_by", length = 100)
    private String lockedBy;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "output_payload", columnDefinition = "jsonb")
    private JsonNode output;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "approval_assignees", columnDefinition = "text[]")
    private String[] approvalAssignees;

    @Column(name = "decision", length = 20)
    private String decision;

    @Column(name = "decided_by", length = 100)
    private String decidedBy;

    @Column(name = "decision_comment", columnDefinition = "TEXT")
    private String decisionComment;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected StepExecution() {
    }

    public StepExecution(WorkflowExecution execution, StepDefinition definition, int sequence, Instant now) {
        this.id = UUID.randomUUID();
        this.workflowExecution = execution;
        this.executionId = execution.getId();
        this.stepKey = definition.key();
        this.stepName = definition.name();
        this.stepType = definition.type().name();
        this.sequence = sequence;
        this.status = StepExecutionStatus.SCHEDULED;
        this.attempt = 1;
        this.createdAt = now;
        this.nextRunAt = now;
    }

    public void claim(String workerId, Instant leaseUntil, Instant now) {
        if (!StepExecutionStatus.CLAIMABLE.contains(status)) {
            throw new InvalidStateTransitionException("step", status, "claim");
        }
        this.status = StepExecutionStatus.RUNNING;
        this.lockedBy = workerId;
        this.lockedUntil = leaseUntil;
        if (startedAt == null) {
            startedAt = now;
        }
    }

    public boolean isLeasedBy(String workerId) {
        return status == StepExecutionStatus.RUNNING && workerId != null && workerId.equals(lockedBy);
    }

    public void complete(JsonNode output, Instant now) {
        requireStatus(StepExecutionStatus.RUNNING, StepExecutionStatus.WAITING_APPROVAL, "complete");
        this.status = StepExecutionStatus.COMPLETED;
        this.output = output;
        this.errorMessage = null;
        end(now);
    }

    public void fail(String message, Instant now) {
        requireStatus(StepExecutionStatus.RUNNING, StepExecutionStatus.WAITING_APPROVAL, "fail");
        this.status = StepExecutionStatus.FAILED;
        this.errorMessage = truncate(message);
        end(now);
    }

    public void scheduleRetry(Instant at, String message) {
        requireStatus(StepExecutionStatus.RUNNING, StepExecutionStatus.RUNNING, "retry");
        this.status = StepExecutionStatus.RETRY_SCHEDULED;
        this.attempt++;
        this.errorMessage = truncate(message);
        this.nextRunAt = at;
        releaseLease();
    }

    /** {@code until} may be null for an approval without expiry: then only a decision resumes it. */
    public void await(Instant until, boolean approval, String[] assignees) {
        requireStatus(StepExecutionStatus.RUNNING, StepExecutionStatus.RUNNING, "wait");
        this.status = approval ? StepExecutionStatus.WAITING_APPROVAL : StepExecutionStatus.WAITING;
        this.waitUntil = until;
        this.nextRunAt = until;
        if (approval) {
            this.approvalAssignees = assignees;
        }
        releaseLease();
    }

    public void recordDecision(String decision, String decidedBy, String comment, Instant now) {
        requireStatus(StepExecutionStatus.WAITING_APPROVAL, StepExecutionStatus.RUNNING, "decide");
        this.decision = decision;
        this.decidedBy = decidedBy;
        this.decisionComment = comment;
        this.decidedAt = now;
    }

    public void cancel(Instant now) {
        if (status.isTerminal()) {
            return;
        }
        this.status = StepExecutionStatus.CANCELLED;
        end(now);
    }

    private void end(Instant now) {
        this.completedAt = now;
        this.nextRunAt = null;
        releaseLease();
    }

    private void releaseLease() {
        this.lockedBy = null;
        this.lockedUntil = null;
    }

    private void requireStatus(StepExecutionStatus a, StepExecutionStatus b, String action) {
        if (status != a && status != b) {
            throw new InvalidStateTransitionException("step", status, action);
        }
    }

    private static String truncate(String message) {
        return message == null || message.length() <= 4000 ? message : message.substring(0, 4000);
    }

    public UUID getId() {
        return id;
    }

    public WorkflowExecution getWorkflowExecution() {
        return workflowExecution;
    }

    public UUID getExecutionId() {
        return executionId;
    }

    public String getStepKey() {
        return stepKey;
    }

    public String getStepName() {
        return stepName;
    }

    public String getStepType() {
        return stepType;
    }

    public Integer getSequence() {
        return sequence;
    }

    public StepExecutionStatus getStatus() {
        return status;
    }

    public int getAttempt() {
        return attempt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getNextRunAt() {
        return nextRunAt;
    }

    public Instant getWaitUntil() {
        return waitUntil;
    }

    public String getLockedBy() {
        return lockedBy;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public JsonNode getOutput() {
        return output;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public String[] getApprovalAssignees() {
        return approvalAssignees;
    }

    public String getDecision() {
        return decision;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public String getDecisionComment() {
        return decisionComment;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
