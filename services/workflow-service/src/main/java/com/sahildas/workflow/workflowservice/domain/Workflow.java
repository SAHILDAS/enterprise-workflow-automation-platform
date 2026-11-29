package com.sahildas.workflow.workflowservice.domain;

import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

/**
 * A named automation. Its steps live in {@link WorkflowVersion}s; {@code activeVersionNumber}
 * says which published version new runs use.
 */
@Entity
@Table(name = "workflows")
public class Workflow {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WorkflowStatus status;

    @Column(name = "active_version_number")
    private Integer activeVersionNumber;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", length = 100, updatable = false)
    private String createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "archived_at")
    private Instant archivedAt;

    // Run statistics are maintained by WorkflowStatsService with direct SQL updates, never by
    // saving this entity, so a user edit can't overwrite them with stale values.
    @Column(name = "run_count", nullable = false, updatable = false)
    private long runCount;

    @Column(name = "failure_count", nullable = false, updatable = false)
    private long failureCount;

    @Column(name = "last_run_at", insertable = false, updatable = false)
    private Instant lastRunAt;

    @Column(name = "last_run_status", length = 30, insertable = false, updatable = false)
    private String lastRunStatus;

    @Version
    private Long version;

    protected Workflow() {
    }

    public Workflow(String name, String description, String actor, Instant now) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.description = description;
        this.status = WorkflowStatus.DRAFT;
        this.createdAt = now;
        this.createdBy = actor;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void rename(String name, String description, String actor, Instant now) {
        requireNotArchived("update");
        this.name = name;
        this.description = description;
        touch(actor, now);
    }

    public void activate(int versionNumber, String actor, Instant now) {
        transition(WorkflowStatus.ACTIVE, "activate");
        this.activeVersionNumber = versionNumber;
        touch(actor, now);
    }

    public void deactivate(String actor, Instant now) {
        if (status != WorkflowStatus.ACTIVE) {
            throw new InvalidStateTransitionException("workflow", status, "deactivate");
        }
        this.status = WorkflowStatus.INACTIVE;
        touch(actor, now);
    }

    public void archive(String actor, Instant now) {
        transition(WorkflowStatus.ARCHIVED, "archive");
        this.archivedAt = now;
        touch(actor, now);
    }

    public void requireNotArchived(String action) {
        if (status == WorkflowStatus.ARCHIVED) {
            throw new InvalidStateTransitionException("workflow", status, action);
        }
    }

    private void transition(WorkflowStatus target, String action) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStateTransitionException("workflow", status, action);
        }
        this.status = target;
    }

    private void touch(String actor, Instant now) {
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public WorkflowStatus getStatus() {
        return status;
    }

    public Integer getActiveVersionNumber() {
        return activeVersionNumber;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public long getRunCount() {
        return runCount;
    }

    public long getFailureCount() {
        return failureCount;
    }

    public Instant getLastRunAt() {
        return lastRunAt;
    }

    public String getLastRunStatus() {
        return lastRunStatus;
    }

    public Long getVersion() {
        return version;
    }
}
