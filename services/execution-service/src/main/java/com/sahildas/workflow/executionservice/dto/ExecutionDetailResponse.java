package com.sahildas.workflow.executionservice.dto;

import java.util.List;

public record ExecutionDetailResponse(ExecutionResponse execution, List<StepExecutionResponse> steps) {
}
