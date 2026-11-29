package com.sahildas.workflow.executionservice.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ApprovalResponse(
        UUID executionId,
        UUID workflowId,
        String workflowName,
        Integer versionNumber,
        String stepKey,
        String stepName,
        List<String> assignees,
        String instructions,
        String initiatedBy,
        Instant requestedAt,
        Instant expiresAt
) {
}
