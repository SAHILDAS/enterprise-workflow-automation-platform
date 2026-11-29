package com.sahildas.workflow.executionservice.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;
import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * One run of a workflow. Holds a frozen copy of the definition it started with and a context
 * document ({@code {input, steps: {key: {status, output}}}}) that steps read from via templates.
 */
@Entity
@Table(name = "workflow_executions")
public class WorkflowExecution {

    @Id
    private UUID id;

    @Column(name = "workflow_id", nullable = false, updatable = false)
    private UUID workflowId;

    @Column(name = "workflow_version_id", updatable = false)
    private UUID workflowVersionId;

    @Column(name = "workflow_name", length = 200, updatable = false)
    private String workflowName;

    @Column(name = "version_number", updatable = false)
    private Integer versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ExecutionStatus status;

    @Column(name = "trigger_type", nullable = false, length = 30, updatable = false)
    private String triggerType;

    @Column(name = "initiated_by", length = 100, updatable = false)
    private String initiatedBy;

    @Column(name = "idempotency_key", length = 200, updatable = false)
    private String idempotencyKey;

    /** {@code null} for runs created before the engine existed. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "definition_snapshot", columnDefinition = "jsonb", updatable = false)
    private JsonNode definitionSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_payload", columnDefinition = "jsonb", updatable = false)
    private JsonNode input;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode context;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "output_payload", columnDefinition = "jsonb")
    private JsonNode output;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "current_step_key", length = 64)
    private String currentStepKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "deadline_at")
    private Instant deadlineAt;

    @Version
    private Long version;

    protected WorkflowExecution() {
    }

    public static WorkflowExecution start(WorkflowDefinitionSnapshot snapshot, JsonNode snapshotJson, JsonNode input,
                                          String initiatedBy, String idempotencyKey, Instant now, Instant deadline) {
        WorkflowExecution execution = new WorkflowExecution();
        execution.id = UUID.randomUUID();
        execution.workflowId = snapshot.workflowId();
        execution.workflowVersionId = snapshot.versionId();
        execution.workflowName = snapshot.workflowName();
        execution.versionNumber = snapshot.versionNumber();
        execution.status = ExecutionStatus.RUNNING;
        execution.triggerType = "API";
        execution.initiatedBy = initiatedBy;
        execution.idempotencyKey = idempotencyKey;
        execution.definitionSnapshot = snapshotJson;
        execution.input = input;
        ObjectNode context = JsonNodeFactory.instance.objectNode();
        context.set("input", input == null ? JsonNodeFactory.instance.objectNode() : input.deepCopy());
        context.putObject("steps");
        context.putObject("execution")
                .put("id", execution.id.toString())
                .put("workflowId", snapshot.workflowId().toString())
                .put("versionNumber", snapshot.versionNumber());
        execution.context = context;
        execution.currentStepKey = snapshot.firstStep().key();
        execution.createdAt = now;
        execution.startedAt = now;
        execution.updatedAt = now;
        execution.deadlineAt = deadline;
        return execution;
    }

    /** Stores a finished step's result where later templates and conditions can read it. */
    public void recordStepResult(String stepKey, String stepStatus, JsonNode stepOutput, Instant now) {
        ObjectNode updated = context == null ? JsonNodeFactory.instance.objectNode() : (ObjectNode) context.deepCopy();
        ObjectNode steps = updated.has("steps") && updated.get("steps").isObject()
                ? (ObjectNode) updated.get("steps") : updated.putObject("steps");
        ObjectNode entry = steps.putObject(stepKey);
        entry.put("status", stepStatus);
        entry.set("output", stepOutput == null ? JsonNodeFactory.instance.nullNode() : stepOutput);
        this.context = updated;
        this.updatedAt = now;
    }

    public void moveTo(String stepKey, Instant now) {
        requireActive("advance");
        this.currentStepKey = stepKey;
        this.status = ExecutionStatus.RUNNING;
        this.updatedAt = now;
    }

    public void markWaiting(Instant now) {
        requireActive("pause");
        this.status = ExecutionStatus.WAITING;
        this.updatedAt = now;
    }

    public void markRunning(Instant now) {
        requireActive("resume");
        this.status = ExecutionStatus.RUNNING;
        this.updatedAt = now;
    }

    public void complete(JsonNode output, Instant now) {
        requireActive("complete");
        this.status = ExecutionStatus.COMPLETED;
        this.output = output;
        finish(now);
    }

    public void fail(String errorMessage, Instant now) {
        requireActive("fail");
        this.status = ExecutionStatus.FAILED;
        this.errorMessage = truncate(errorMessage);
        finish(now);
    }

    public void cancel(String reason, Instant now) {
        if (status.isTerminal()) {
            throw new InvalidStateTransitionException("execution", status, "cancel");
        }
        this.status = ExecutionStatus.CANCELLED;
        this.errorMessage = truncate(reason);
        finish(now);
    }

    public void timeOut(Instant now) {
        requireActive("time out");
        this.status = ExecutionStatus.TIMED_OUT;
        this.errorMessage = "Execution exceeded its deadline of " + deadlineAt;
        finish(now);
    }

    /** Re-opens a FAILED or TIMED_OUT run so it can continue from {@link #getCurrentStepKey()}. */
    public void reopenForRetry(Instant now, Instant newDeadline) {
        if (status != ExecutionStatus.FAILED && status != ExecutionStatus.TIMED_OUT) {
            throw new InvalidStateTransitionException("execution", status, "retry");
        }
        if (definitionSnapshot == null) {
            throw new InvalidStateTransitionException("legacy execution", status, "retry");
        }
        this.status = ExecutionStatus.RUNNING;
        this.errorMessage = null;
        this.completedAt = null;
        this.deadlineAt = newDeadline;
        this.updatedAt = now;
    }

    public boolean isLegacy() {
        return definitionSnapshot == null;
    }

    private void requireActive(String action) {
        if (status != ExecutionStatus.RUNNING && status != ExecutionStatus.WAITING) {
            throw new InvalidStateTransitionException("execution", status, action);
        }
    }

    private void finish(Instant now) {
        this.completedAt = now;
        this.updatedAt = now;
    }

    private static String truncate(String message) {
        return message == null || message.length() <= 4000 ? message : message.substring(0, 4000);
    }

    public UUID getId() {
        return id;
    }

    public UUID getWorkflowId() {
        return workflowId;
    }

    public UUID getWorkflowVersionId() {
        return workflowVersionId;
    }

    public String getWorkflowName() {
        return workflowName;
    }

    public Integer getVersionNumber() {
        return versionNumber;
    }

    public ExecutionStatus getStatus() {
        return status;
    }

    public String getTriggerType() {
        return triggerType;
    }

    public String getInitiatedBy() {
        return initiatedBy;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public JsonNode getDefinitionSnapshot() {
        return definitionSnapshot;
    }

    public JsonNode getInput() {
        return input;
    }

    public JsonNode getContext() {
        return context;
    }

    public JsonNode getOutput() {
        return output;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public String getCurrentStepKey() {
        return currentStepKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getDeadlineAt() {
        return deadlineAt;
    }

    public Long getVersion() {
        return version;
    }
}
