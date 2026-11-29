package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * Request was well-formed but violates business rules (e.g. publishing an invalid definition).
 */
public class UnprocessableEntityException extends PlatformException {

    private final List<FieldProblem> errors;

    public UnprocessableEntityException(String code, String detail, List<FieldProblem> errors) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, "Unprocessable request", detail);
        this.errors = List.copyOf(errors);
    }

    public List<FieldProblem> errors() {
        return errors;
    }
}
