package com.sahildas.workflow.workflowservice.domain;

import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowLifecycleTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void activateDeactivateAndArchive() {
        Workflow workflow = new Workflow("Onboarding", null, "alice", NOW);
        workflow.activate(1, "alice", NOW);
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.ACTIVE);
        assertThat(workflow.getActiveVersionNumber()).isEqualTo(1);

        workflow.deactivate("bob", NOW);
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.INACTIVE);
        assertThat(workflow.getUpdatedBy()).isEqualTo("bob");

        workflow.archive("bob", NOW);
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.ARCHIVED);
        assertThat(workflow.getArchivedAt()).isEqualTo(NOW);
    }

    @Test
    void archivedWorkflowIsFrozen() {
        Workflow workflow = new Workflow("Onboarding", null, "alice", NOW);
        workflow.archive("alice", NOW);

        assertThatThrownBy(() -> workflow.activate(1, "alice", NOW)).isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> workflow.rename("x", null, "alice", NOW)).isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> workflow.archive("alice", NOW)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void cannotDeactivateADraft() {
        Workflow workflow = new Workflow("Onboarding", null, "alice", NOW);
        assertThatThrownBy(() -> workflow.deactivate("alice", NOW))
                .isInstanceOf(InvalidStateTransitionException.class)
                .hasMessageContaining("DRAFT");
    }

    @Test
    void publishedVersionIsImmutable() {
        Workflow workflow = new Workflow("Onboarding", null, "alice", NOW);
        WorkflowVersion version = new WorkflowVersion(workflow, 1, null, "alice", NOW);
        version.publish("alice", NOW);

        assertThat(version.getStatus()).isEqualTo(WorkflowVersionStatus.PUBLISHED);
        assertThatThrownBy(() -> version.clearSteps(NOW)).isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> version.publish("alice", NOW)).isInstanceOf(InvalidStateTransitionException.class);

        version.deprecate(NOW);
        assertThat(version.getStatus()).isEqualTo(WorkflowVersionStatus.DEPRECATED);
        assertThat(version.isRunnable()).isTrue();
    }
}
