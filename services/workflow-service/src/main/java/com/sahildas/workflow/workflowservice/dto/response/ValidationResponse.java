package com.sahildas.workflow.workflowservice.dto.response;

import com.sahildas.workflow.platform.error.FieldProblem;

import java.util.List;

public record ValidationResponse(boolean valid, List<FieldProblem> errors) {

    public static ValidationResponse of(List<FieldProblem> errors) {
        return new ValidationResponse(errors.isEmpty(), errors);
    }
}
