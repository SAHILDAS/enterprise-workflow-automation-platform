package com.sahildas.workflow.workflowservice.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Replaces every step of a draft. The first step is the entry point. */
public record UpdateDefinitionRequest(
        @Size(max = 500) String changeNote,
        @NotNull @Size(max = 100) List<@Valid @NotNull StepRequest> steps
) {
}
