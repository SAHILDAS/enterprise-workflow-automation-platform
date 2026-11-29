package com.sahildas.workflow.workflowservice.dto.response;

import com.sahildas.workflow.contracts.definition.StepDefinition;

import java.util.List;

public record VersionDetailResponse(
        VersionSummaryResponse version,
        List<StepDefinition> steps
) {
}
