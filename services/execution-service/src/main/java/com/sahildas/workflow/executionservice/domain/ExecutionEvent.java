package com.sahildas.workflow.executionservice.domain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Append-only audit trail of everything that happened during a run. */
@Entity
@Table(name = "execution_events")
public class ExecutionEvent {

    @Id
    private UUID id;

    @Column(name = "execution_id", nullable = false, updatable = false)
    private UUID executionId;

    @Column(name = "step_key", length = 64, updatable = false)
    private String stepKey;

    @Column(nullable = false, length = 50, updatable = false)
    private String type;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", updatable = false)
    private JsonNode details;

    @Column(name = "actor", length = 100, updatable = false)
    private String actor;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected ExecutionEvent() {
    }

    public ExecutionEvent(UUID executionId, String stepKey, String type, String message, JsonNode details,
                          String actor, Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.executionId = executionId;
        this.stepKey = stepKey;
        this.type = type;
        this.message = message == null || message.length() <= 4000 ? message : message.substring(0, 4000);
        this.details = details;
        this.actor = actor;
        this.occurredAt = occurredAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getExecutionId() {
        return executionId;
    }

    public String getStepKey() {
        return stepKey;
    }

    public String getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public JsonNode getDetails() {
        return details;
    }

    public String getActor() {
        return actor;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
