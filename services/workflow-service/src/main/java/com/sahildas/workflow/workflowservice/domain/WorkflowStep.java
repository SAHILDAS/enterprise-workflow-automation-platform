package com.sahildas.workflow.workflowservice.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.StepType;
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

@Entity
@Table(name = "workflow_steps")
public class WorkflowStep {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_version_id", nullable = false, updatable = false)
    private WorkflowVersion workflowVersion;

    @Column(name = "step_key", nullable = false, length = 64)
    private String stepKey;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 50)
    private StepType stepType;

    @Column(nullable = false)
    private Integer sequence;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode config;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "retry_policy", columnDefinition = "jsonb")
    private JsonNode retryPolicy;

    @Column(name = "timeout_seconds")
    private Integer timeoutSeconds;

    @Column(name = "next_step_key", length = 64)
    private String nextStepKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode branches;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkflowStep() {
    }

    public WorkflowStep(WorkflowVersion workflowVersion, int sequence, String stepKey, String name, StepType stepType,
                        JsonNode config, JsonNode retryPolicy, Integer timeoutSeconds, String nextStepKey,
                        JsonNode branches, Instant now) {
        this.id = UUID.randomUUID();
        this.workflowVersion = workflowVersion;
        this.sequence = sequence;
        this.stepKey = stepKey;
        this.name = name;
        this.stepType = stepType;
        this.config = config;
        this.retryPolicy = retryPolicy;
        this.timeoutSeconds = timeoutSeconds;
        this.nextStepKey = nextStepKey;
        this.branches = branches;
        this.createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public WorkflowVersion getWorkflowVersion() {
        return workflowVersion;
    }

    public String getStepKey() {
        return stepKey;
    }

    public String getName() {
        return name;
    }

    public StepType getStepType() {
        return stepType;
    }

    public Integer getSequence() {
        return sequence;
    }

    public JsonNode getConfig() {
        return config;
    }

    public JsonNode getRetryPolicy() {
        return retryPolicy;
    }

    public Integer getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public String getNextStepKey() {
        return nextStepKey;
    }

    public JsonNode getBranches() {
        return branches;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
