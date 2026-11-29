package com.sahildas.workflow.workflowservice.exception;

import com.sahildas.workflow.platform.error.ConflictException;

public class WorkflowAlreadyExistsException extends ConflictException {

    public WorkflowAlreadyExistsException(String name) {
        super("workflow-name-taken", "A workflow named '" + name + "' already exists");
    }
}
