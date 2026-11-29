package com.sahildas.workflow.platform.error;

/**
 * One validation problem. {@code field} is a path such as {@code steps[2].config.url}.
 */
public record FieldProblem(String field, String message) {
}
