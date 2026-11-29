package com.sahildas.workflow.workflowservice.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Shape checks only. Whether the steps make a runnable workflow (targets exist, no cycles,
 * valid config) is checked by validate/publish, so incomplete drafts can still be saved.
 */
public record StepRequest(
        @NotBlank
        @Pattern(regexp = "^[a-z][a-z0-9_-]{0,63}$",
                message = "must start with a lowercase letter and contain only a-z, 0-9, '_' or '-' (max 64)")
        String key,

        @NotBlank @Size(max = 200)
        String name,

        @NotNull
        StepType type,

        JsonNode config,

        RetryPolicy retryPolicy,

        Integer timeoutSeconds,

        @Size(max = 64)
        String next,

        @Size(max = 20)
        List<Branch> branches
) {
}
