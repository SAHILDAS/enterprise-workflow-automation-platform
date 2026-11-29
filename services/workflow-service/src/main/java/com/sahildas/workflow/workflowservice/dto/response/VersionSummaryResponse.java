package com.sahildas.workflow.workflowservice.dto.response;

import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;

import java.time.Instant;
import java.util.UUID;

public record VersionSummaryResponse(
        UUID id,
        UUID workflowId,
        int versionNumber,
        WorkflowVersionStatus status,
        boolean active,
        String changeNote,
        int stepCount,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        Instant publishedAt,
        String publishedBy,
        Long lockVersion
) {
}
