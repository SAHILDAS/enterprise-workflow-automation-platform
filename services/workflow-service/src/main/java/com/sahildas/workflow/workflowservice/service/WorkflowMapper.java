package com.sahildas.workflow.workflowservice.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.workflowservice.domain.Workflow;
import com.sahildas.workflow.workflowservice.domain.WorkflowStep;
import com.sahildas.workflow.workflowservice.domain.WorkflowVersion;
import com.sahildas.workflow.workflowservice.dto.request.StepRequest;
import com.sahildas.workflow.workflowservice.dto.response.VersionDetailResponse;
import com.sahildas.workflow.workflowservice.dto.response.VersionSummaryResponse;
import com.sahildas.workflow.workflowservice.dto.response.WorkflowResponse;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Component
public class WorkflowMapper {

    private static final TypeReference<List<Branch>> BRANCHES = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    public WorkflowMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public WorkflowResponse toResponse(Workflow workflow) {
        return new WorkflowResponse(
                workflow.getId(),
                workflow.getName(),
                workflow.getDescription(),
                workflow.getStatus(),
                workflow.getActiveVersionNumber(),
                new WorkflowResponse.RunStats(workflow.getRunCount(), workflow.getFailureCount(),
                        workflow.getLastRunAt(), workflow.getLastRunStatus()),
                workflow.getCreatedAt(),
                workflow.getCreatedBy(),
                workflow.getUpdatedAt(),
                workflow.getUpdatedBy(),
                workflow.getVersion()
        );
    }

    public VersionSummaryResponse toSummary(WorkflowVersion version) {
        Workflow workflow = version.getWorkflow();
        return new VersionSummaryResponse(
                version.getId(),
                workflow.getId(),
                version.getVersionNumber(),
                version.getStatus(),
                Objects.equals(workflow.getActiveVersionNumber(), version.getVersionNumber()),
                version.getChangeNote(),
                version.getSteps().size(),
                version.getCreatedAt(),
                version.getCreatedBy(),
                version.getUpdatedAt(),
                version.getPublishedAt(),
                version.getPublishedBy(),
                version.getLockVersion()
        );
    }

    public VersionDetailResponse toDetail(WorkflowVersion version) {
        return new VersionDetailResponse(toSummary(version), toDefinitions(version));
    }

    public List<StepDefinition> toDefinitions(WorkflowVersion version) {
        return version.getSteps().stream().map(this::toDefinition).toList();
    }

    public WorkflowDefinitionSnapshot toSnapshot(WorkflowVersion version) {
        Workflow workflow = version.getWorkflow();
        return new WorkflowDefinitionSnapshot(workflow.getId(), workflow.getName(), version.getId(),
                version.getVersionNumber(), toDefinitions(version));
    }

    public StepDefinition toDefinition(WorkflowStep step) {
        return new StepDefinition(
                step.getStepKey(),
                step.getName(),
                step.getStepType(),
                step.getConfig(),
                step.getRetryPolicy() == null ? null : objectMapper.convertValue(step.getRetryPolicy(), RetryPolicy.class),
                step.getTimeoutSeconds(),
                step.getNextStepKey(),
                step.getBranches() == null ? List.of() : objectMapper.convertValue(step.getBranches(), BRANCHES)
        );
    }

    public StepDefinition toDefinition(StepRequest request) {
        return new StepDefinition(request.key(), request.name(), request.type(), nullIfEmpty(request.config()),
                request.retryPolicy(), request.timeoutSeconds(), blankToNull(request.next()), request.branches());
    }

    public WorkflowStep toEntity(WorkflowVersion version, int sequence, StepDefinition definition, Instant now) {
        return new WorkflowStep(
                version,
                sequence,
                definition.key(),
                definition.name(),
                definition.type(),
                nullIfEmpty(definition.config()),
                definition.retryPolicy() == null ? null : objectMapper.valueToTree(definition.retryPolicy()),
                definition.timeoutSeconds(),
                definition.next(),
                definition.branches().isEmpty() ? null : objectMapper.valueToTree(definition.branches()),
                now
        );
    }

    private static JsonNode nullIfEmpty(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode() ? null : node;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
