package com.sahildas.workflow.workflowservice.domain;

import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One numbered revision of a workflow's steps. Only a DRAFT can be edited; publishing freezes it.
 */
@Entity
@Table(name = "workflow_versions")
public class WorkflowVersion {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_id", nullable = false, updatable = false)
    private Workflow workflow;

    @Column(name = "version_number", nullable = false, updatable = false)
    private Integer versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WorkflowVersionStatus status;

    @Column(name = "change_note", length = 500)
    private String changeNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", length = 100, updatable = false)
    private String createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "published_by", length = 100)
    private String publishedBy;

    @Version
    @Column(name = "lock_version", nullable = false)
    private Long lockVersion;

    @OneToMany(mappedBy = "workflowVersion", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence ASC")
    private List<WorkflowStep> steps = new ArrayList<>();

    protected WorkflowVersion() {
    }

    public WorkflowVersion(Workflow workflow, int versionNumber, String changeNote, String actor, Instant now) {
        this.id = UUID.randomUUID();
        this.workflow = workflow;
        this.versionNumber = versionNumber;
        this.status = WorkflowVersionStatus.DRAFT;
        this.changeNote = changeNote;
        this.createdAt = now;
        this.createdBy = actor;
        this.updatedAt = now;
    }

    /** Removes all steps. Callers must flush before adding replacements (unique step keys). */
    public void clearSteps(Instant now) {
        requireDraft("edit");
        steps.clear();
        this.updatedAt = now;
    }

    public void addStep(WorkflowStep step) {
        requireDraft("edit");
        steps.add(step);
    }

    public void updateChangeNote(String changeNote, Instant now) {
        requireDraft("edit");
        this.changeNote = changeNote;
        this.updatedAt = now;
    }

    public void publish(String actor, Instant now) {
        requireDraft("publish");
        this.status = WorkflowVersionStatus.PUBLISHED;
        this.publishedAt = now;
        this.publishedBy = actor;
        this.updatedAt = now;
    }

    public void deprecate(Instant now) {
        if (status != WorkflowVersionStatus.PUBLISHED) {
            throw new InvalidStateTransitionException("workflow version", status, "deprecate");
        }
        this.status = WorkflowVersionStatus.DEPRECATED;
        this.updatedAt = now;
    }

    public boolean isRunnable() {
        return status != WorkflowVersionStatus.DRAFT;
    }

    private void requireDraft(String action) {
        if (status != WorkflowVersionStatus.DRAFT) {
            throw new InvalidStateTransitionException("workflow version", status, action);
        }
    }

    public UUID getId() {
        return id;
    }

    public Workflow getWorkflow() {
        return workflow;
    }

    public Integer getVersionNumber() {
        return versionNumber;
    }

    public WorkflowVersionStatus getStatus() {
        return status;
    }

    public String getChangeNote() {
        return changeNote;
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

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public String getPublishedBy() {
        return publishedBy;
    }

    public Long getLockVersion() {
        return lockVersion;
    }

    public List<WorkflowStep> getSteps() {
        return Collections.unmodifiableList(steps);
    }
}
