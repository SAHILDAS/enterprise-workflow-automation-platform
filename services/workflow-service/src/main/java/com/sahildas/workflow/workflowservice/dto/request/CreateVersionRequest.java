package com.sahildas.workflow.workflowservice.dto.request;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * @param cloneFrom version to copy steps from; defaults to the latest published version, or
 *                  an empty draft if nothing has been published yet
 */
public record CreateVersionRequest(
        @Positive Integer cloneFrom,
        @Size(max = 500) String changeNote
) {
}
