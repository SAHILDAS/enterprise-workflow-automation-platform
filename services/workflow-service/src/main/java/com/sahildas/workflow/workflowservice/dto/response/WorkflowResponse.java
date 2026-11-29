package com.sahildas.workflow.workflowservice.dto.response;

import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowResponse(
        UUID id,
        String name,
        String description,
        WorkflowStatus status,
        Integer activeVersionNumber,
        RunStats stats,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy,
        Long version
) {

    public record RunStats(long runCount, long failureCount, Instant lastRunAt, String lastRunStatus) {
    }
}
