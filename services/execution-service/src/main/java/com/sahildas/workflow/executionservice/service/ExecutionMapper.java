package com.sahildas.workflow.executionservice.service;

import com.sahildas.workflow.executionservice.domain.ExecutionEvent;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.dto.ExecutionResponse;
import com.sahildas.workflow.executionservice.dto.StepExecutionResponse;
import com.sahildas.workflow.executionservice.dto.TimelineEntryResponse;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class ExecutionMapper {

    public ExecutionResponse toResponse(WorkflowExecution e) {
        return new ExecutionResponse(e.getId(), e.getWorkflowId(), e.getWorkflowName(), e.getVersionNumber(),
                e.getStatus(), e.getCurrentStepKey(), e.getInitiatedBy(), e.getTriggerType(), e.getInput(),
                e.getOutput(), e.getErrorMessage(), e.getCreatedAt(), e.getStartedAt(), e.getCompletedAt(),
                e.getDeadlineAt(), e.isLegacy(), e.getVersion());
    }

    public StepExecutionResponse toResponse(StepExecution s) {
        StepExecutionResponse.Approval approval = null;
        if ("APPROVAL".equals(s.getStepType())) {
            List<String> assignees = s.getApprovalAssignees() == null ? List.of() : Arrays.asList(s.getApprovalAssignees());
            approval = new StepExecutionResponse.Approval(assignees, s.getDecision(), s.getDecidedBy(),
                    s.getDecisionComment(), s.getDecidedAt(), s.getWaitUntil());
        }
        return new StepExecutionResponse(s.getId(), s.getStepKey(), s.getStepName(), s.getStepType(), s.getSequence(),
                s.getStatus(), s.getAttempt(), s.getCreatedAt(), s.getStartedAt(), s.getCompletedAt(),
                s.getNextRunAt(), s.getOutput(), s.getErrorMessage(), approval);
    }

    public TimelineEntryResponse toResponse(ExecutionEvent e) {
        return new TimelineEntryResponse(e.getId(), e.getStepKey(), e.getType(), e.getMessage(), e.getDetails(),
                e.getActor(), e.getOccurredAt());
    }
}
