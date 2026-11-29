package com.sahildas.workflow.executionservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.dto.ApprovalResponse;
import com.sahildas.workflow.executionservice.dto.ExecutionResponse;
import com.sahildas.workflow.executionservice.engine.ExecutionProgressor;
import com.sahildas.workflow.executionservice.engine.SnapshotReader;
import com.sahildas.workflow.executionservice.engine.StepResult;
import com.sahildas.workflow.executionservice.engine.handlers.ApprovalStepHandler;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.repository.WorkflowExecutionRepository;
import com.sahildas.workflow.platform.error.ConflictException;
import com.sahildas.workflow.platform.error.NotFoundException;
import com.sahildas.workflow.platform.security.CurrentUser;
import com.sahildas.workflow.platform.security.PlatformSecurityProperties;
import com.sahildas.workflow.platform.security.Scopes;
import com.sahildas.workflow.platform.web.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
public class ApprovalService {

    public enum Decision { APPROVED, REJECTED }

    private final WorkflowExecutionRepository executions;
    private final StepExecutionRepository steps;
    private final SnapshotReader snapshots;
    private final ExecutionProgressor progressor;
    private final ExecutionMapper mapper;
    private final ObjectMapper objectMapper;
    private final PlatformSecurityProperties security;
    private final Clock clock;

    public ApprovalService(WorkflowExecutionRepository executions, StepExecutionRepository steps,
                           SnapshotReader snapshots, ExecutionProgressor progressor, ExecutionMapper mapper,
                           ObjectMapper objectMapper, PlatformSecurityProperties security, Clock clock) {
        this.executions = executions;
        this.steps = steps;
        this.snapshots = snapshots;
        this.progressor = progressor;
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.security = security;
        this.clock = clock;
    }

    /** @param assignee only approvals that list this user; {@code "me"} means the caller */
    @Transactional(readOnly = true)
    public PageResponse<ApprovalResponse> pending(String assignee, Pageable pageable) {
        String user = "me".equalsIgnoreCase(assignee) ? CurrentUser.username() : assignee;
        Page<StepExecution> page = user == null || user.isBlank()
                ? steps.findPendingApprovals(pageable)
                : steps.findPendingApprovalsFor(user, pageable);
        return PageResponse.of(page, this::toApproval);
    }

    @Transactional
    public ExecutionResponse decide(UUID executionId, String stepKey, Decision decision, String comment) {
        WorkflowExecution execution = executions.lockById(executionId)
                .orElseThrow(() -> new NotFoundException("Execution", executionId));
        StepExecution step = steps.lockPendingApproval(executionId, stepKey)
                .orElseThrow(() -> new ConflictException("no-pending-approval",
                        "Step '" + stepKey + "' of this execution is not waiting for approval"));
        String actor = CurrentUser.username();
        requireAllowed(step, actor);

        Instant now = clock.instant();
        StepDefinition definition = snapshots.step(execution, stepKey);
        step.recordDecision(decision.name(), actor, comment, now);
        var output = objectMapper.createObjectNode()
                .put("decision", decision.name())
                .put("decidedBy", actor)
                .put("comment", comment)
                .put("decidedAt", now.toString());

        if (decision == Decision.REJECTED && ApprovalStepHandler.failsOnReject(definition.config())) {
            progressor.failStep(execution, step, definition,
                    "Rejected by " + actor + (comment == null || comment.isBlank() ? "" : ": " + comment), false, now);
        } else {
            progressor.completeStep(execution, step, definition, StepResult.Success.of(output), actor, now);
        }
        return mapper.toResponse(execution);
    }

    /** With security on, a named assignee list is binding (admins may always decide). */
    private void requireAllowed(StepExecution step, String actor) {
        if (!security.isEnabled() || CurrentUser.hasAuthority(Scopes.ADMIN)) {
            return;
        }
        String[] assignees = step.getApprovalAssignees();
        if (assignees != null && assignees.length > 0 && !Arrays.asList(assignees).contains(actor)) {
            throw new AccessDeniedException("Only " + String.join(", ", assignees) + " can decide this approval");
        }
    }

    private ApprovalResponse toApproval(StepExecution step) {
        WorkflowExecution execution = step.getWorkflowExecution();
        String instructions = null;
        try {
            var definition = snapshots.step(execution, step.getStepKey());
            if (definition.config() != null && definition.config().hasNonNull("instructions")) {
                instructions = definition.config().get("instructions").asText();
            }
        } catch (RuntimeException ignored) {
            // legacy row without a definition
        }
        List<String> assignees = step.getApprovalAssignees() == null ? List.of() : Arrays.asList(step.getApprovalAssignees());
        return new ApprovalResponse(execution.getId(), execution.getWorkflowId(), execution.getWorkflowName(),
                execution.getVersionNumber(), step.getStepKey(), step.getStepName(), assignees, instructions,
                execution.getInitiatedBy(), step.getStartedAt() != null ? step.getStartedAt() : step.getCreatedAt(),
                step.getWaitUntil());
    }
}
