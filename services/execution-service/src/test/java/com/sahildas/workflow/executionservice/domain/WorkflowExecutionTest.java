package com.sahildas.workflow.executionservice.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;
import com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus;
import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowExecutionTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final StepDefinition STEP = new StepDefinition("a", "A", StepType.DELAY, null, null, null, null, List.of());
    private static final WorkflowDefinitionSnapshot SNAPSHOT =
            new WorkflowDefinitionSnapshot(UUID.randomUUID(), "wf", UUID.randomUUID(), 1, List.of(STEP));

    private WorkflowExecution newExecution() {
        return WorkflowExecution.start(SNAPSHOT, JSON.valueToTree(SNAPSHOT), JSON.createObjectNode().put("x", 1),
                "alice", null, NOW, NOW.plusSeconds(60));
    }

    @Test
    void startBuildsContext() {
        WorkflowExecution execution = newExecution();
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        assertThat(execution.getContext().at("/input/x").asInt()).isEqualTo(1);
        assertThat(execution.getContext().at("/execution/id").asText()).isEqualTo(execution.getId().toString());
        assertThat(execution.getCurrentStepKey()).isEqualTo("a");
    }

    @Test
    void terminalStatesAreFinal() {
        WorkflowExecution execution = newExecution();
        execution.complete(null, NOW);
        assertThatThrownBy(() -> execution.fail("x", NOW)).isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> execution.cancel("x", NOW)).isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> execution.reopenForRetry(NOW, NOW)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void failedRunCanBeReopened() {
        WorkflowExecution execution = newExecution();
        execution.fail("boom", NOW);
        execution.reopenForRetry(NOW, NOW.plusSeconds(60));
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        assertThat(execution.getErrorMessage()).isNull();
        assertThat(execution.getCompletedAt()).isNull();
    }

    @Test
    void stepLeaseLifecycle() {
        WorkflowExecution execution = newExecution();
        StepExecution step = new StepExecution(execution, STEP, 0, NOW);
        step.claim("w1", NOW.plusSeconds(300), NOW);
        assertThat(step.isLeasedBy("w1")).isTrue();
        assertThat(step.isLeasedBy("w2")).isFalse();

        step.scheduleRetry(NOW.plusSeconds(5), "flaky");
        assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.RETRY_SCHEDULED);
        assertThat(step.getAttempt()).isEqualTo(2);
        assertThat(step.getLockedBy()).isNull();
        assertThatThrownBy(() -> step.complete(null, NOW)).isInstanceOf(InvalidStateTransitionException.class);
    }
}
